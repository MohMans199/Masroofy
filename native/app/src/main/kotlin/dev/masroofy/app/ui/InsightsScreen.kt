package dev.masroofy.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.masroofy.core.*
import java.time.LocalDate

/** شاشة التحليل الكامل: كل ملاحظات الموقع عن فلوسك + تفصيل بنود الشهر بالأرقام. */
@Composable fun InsightsScreen(env: Env, back: () -> Unit, onAssistant: () -> Unit = {}) {
    val l = env.ledger
    val notes = remember(l.txs.size, env.budgets, l.accounts.size) { Insights.forLedger(l, env.budgets) }
    val today = LocalDate.now()
    val ym = String.format(java.util.Locale.US, "%04d-%02d", today.year, today.monthValue)
    val cats = remember(l.txs.size, ym) {
        env.outCats().map { c -> Triple(c, Insights.catSpend(l.txs, c, ym).first, Insights.catSpend(l.txs, c, ym).second) }
            .filter { it.second > 0 }.sortedByDescending { it.third }
    }
    val monthTotal = cats.sumOf { it.third }
    val bad = notes.filter { it.level == "bad" }; val warn = notes.filter { it.level == "warn" }; val good = notes.filter { it.level != "bad" && it.level != "warn" }
    Page("التحليل الذكي", back) {
        item { Big("المساعد المالي — اسأل عن فلوسك", onAssistant, tonal = true) }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("مصروف الشهر", style = MaterialTheme.typography.labelLarge)
                    Text("${fmt(monthTotal)} ج.م", style = MaterialTheme.typography.headlineMedium)
                    Text("${cats.size} بند · ${l.txs.count { it.type == TxType.OUT && it.ts.startsWith(ym) }} عملية", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (notes.isEmpty()) item { GroupCard(Ink.neutralBg) { Text("سجّل أول مصروف وأنا أبدأ أحلّلك.", style = MaterialTheme.typography.titleMedium) } }
        if (bad.isNotEmpty()) { item { SectionTitle("محتاج تصرّف", Icons.Filled.Lightbulb, Ink.expense) }
            bad.forEach { n -> item { GroupCard(Ink.expenseBg) { InsightRow(n) } } } }
        if (warn.isNotEmpty()) { item { SectionTitle("خد بالك", Icons.Filled.Lightbulb, Ink.warn) }
            warn.forEach { n -> item { GroupCard(Ink.warnBg) { InsightRow(n) } } } }
        if (good.isNotEmpty()) { item { SectionTitle("ملاحظات", Icons.Filled.Lightbulb, Ink.info) }
            good.forEach { n -> item { GroupCard(Ink.transferBg) { InsightRow(n) } } } }
        if (cats.isNotEmpty()) { item { SectionTitle("بنود الشهر بالأرقام", Icons.Filled.PieChart, MaterialTheme.colorScheme.tertiary) }
            cats.forEach { (name, count, total) ->
                item { Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text("${fmt(total)} ج.م", style = MaterialTheme.typography.titleMedium, color = Ink.expense)
                        }
                        Prog(if (monthTotal > 0) total / monthTotal else 0.0)
                        Text("$count عملية · ${if (monthTotal > 0) Math.round(total / monthTotal * 100) else 0}% من مصروف الشهر" +
                            (env.budgets[name]?.let { b -> " · ميزانية ${fmt(b)}" } ?: ""), style = MaterialTheme.typography.bodySmall)
                    } } }
            } }
    }
}
