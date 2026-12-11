package dev.masroofy.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import dev.masroofy.app.MasroofyApp
import dev.masroofy.app.data.CategoryEntity
import dev.masroofy.app.data.Repository
import dev.masroofy.core.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** كل اللي الشاشات محتاجاها: المخزن، دفتر الحسابات الحالي، الحركات بصيغة الموقع، ورسائل الأخطاء. */
class Env(val act: FragmentActivity, val app: MasroofyApp, val repo: Repository, val ledger: Ledger, val txs: List<J>, val snack: SnackbarHostState, val scope: CoroutineScope,
          val categories: List<CategoryEntity>, val budgets: Map<String, Double>, val settings: Map<String, String>, val pending: Int) {
    fun toast(msg: String) { scope.launch { snack.showSnackbar(msg) } }
    /** تشغيل عملية: أي خطأ بيظهر للمستخدم برسالة بدل ما التطبيق يقع. */
    fun run(okMsg: String? = null, block: suspend () -> Unit) { scope.launch { try { block(); if (okMsg != null) snack.showSnackbar(okMsg) } catch (e: Exception) { snack.showSnackbar(e.message ?: "تعذر التنفيذ") } } }
    val egpAccs get() = ledger.accounts.filter { !it.archived && it.unit == "EGP" }
    fun accName(id: String) = ledger.accounts.firstOrNull { it.id == id }?.name ?: if (id.isEmpty()) "معايا (مش في حساب)" else "حساب محذوف"
    fun outCats() = categories.filter { it.kind == "out" && !it.hidden }.map { it.name }
    fun inCats() = categories.filter { it.kind == "in" && !it.hidden }.map { it.name }
    fun txsOf(ref: String) = txs.filter { it["ref"] == ref }.sortedByDescending { it["ts"].toString() }
    fun debtLeft(d: J) = ledger.debtStats(Debt(d["id"].toString(), d["who"]?.toString() ?: "", if (d["dir"] == "forMe") DebtDir.FOR_ME else DebtDir.ON_ME, WebSync.num(d["principal"]))).left
    fun trustStats(t: J) = ledger.trustStats(Trust(t["id"].toString(), t["name"]?.toString() ?: ""))
}

/** عنوان الحركة بالعربي: نوعها في كلمات، وإيه اللي اتصرف فيه أو جت منين. عمره ما بيرجّع مفتاح خام ولا فاضي. */
fun txTitle(l: Ledger, t: Tx): String {
    val accName = { id: String -> l.accounts.firstOrNull { it.id == id }?.name ?: "—" }
    val trustName = { id: String -> l.trusts.firstOrNull { it.id == id }?.name ?: "—" }
    val debt = l.debts.firstOrNull { it.id == t.ref }
    return when (t.type) {
        TxType.MOVE -> "من ${accName(t.acc)} إلى ${accName(t.to)}"
        TxType.ADJ -> "تسوية رصيد" + (if (t.reason.isNotBlank()) ": " + t.reason else "")
        TxType.TRUST_IN -> if (l.trusts.none { it.id == t.ref }) "أمانة محذوفة" else (if (t.kind == "refill") "رجّعت للأمانة: " else "استلام أمانة: ") + trustName(t.ref)
        TxType.TRUST_OUT -> if (l.trusts.none { it.id == t.ref }) "أمانة محذوفة" else when (t.kind) {
            "return" -> "تسليم أمانة: " + trustName(t.ref)
            "borrow" -> "سحبت من أمانة لنفسي: " + trustName(t.ref)
            else -> "صرف من أمانة: " + trustName(t.ref)
        }
        TxType.DEBT_NEW -> if (debt == null) "دين محذوف" else (if (debt.dir == DebtDir.FOR_ME) "سلّفت " else "استلفت من ") + debt.who.ifBlank { t.note.ifBlank { "دين" } }
        TxType.DEBT_PAY -> if (debt == null) "دين محذوف" else (if (debt.dir == DebtDir.FOR_ME) "تحصيل من " else "سداد لـ ") + debt.who.ifBlank { t.note.ifBlank { "دين" } }
        TxType.JAM_PAY -> "قسط جمعية" + (if (t.note.isNotBlank()) ": " + t.note else "")
        TxType.JAM_GET -> "قبض جمعية" + (if (t.note.isNotBlank()) ": " + t.note else "")
        TxType.INV_OUT -> "استثمار" + (if (t.note.isNotBlank()) ": " + t.note else "")
        TxType.INV_IN -> "بيع استثمار" + (if (t.note.isNotBlank()) ": " + t.note else "")
        TxType.IN, TxType.OUT -> t.cat.ifBlank { t.note }.ifBlank { if (t.type == TxType.IN) "دخل" else "صرف" }
        else -> t.cat.ifBlank { t.note }.ifBlank { "حركة" }
    }
}

/** الشارة الصغيرة جانب الحركة (أمانة/دين/تحويل...). */
fun txTag(t: Tx): String = when (t.type) {
    TxType.MOVE -> "تحويل"
    TxType.TRUST_IN -> "أمانة"
    TxType.TRUST_OUT -> if (t.kind == "borrow") "لازم يتردّ" else "أمانة"
    else -> ""
}

fun tsOf(date: String): String = if (isDate(date)) date + "T" + java.time.LocalTime.now().withSecond(0).withNano(0).toString().take(5) else java.time.LocalDateTime.now().withSecond(0).withNano(0).toString()
fun str(x: Any?) = x?.toString() ?: ""
fun num(x: Any?) = WebSync.num(x)
fun accOpts(env: Env, withOut: String?, first: String? = null): List<Pair<String, String>> =
    (if (first != null) listOf("" to first) else emptyList()) + env.egpAccs.map { it.id to it.name } + (if (withOut != null) listOf(Actions.OUT to withOut) else emptyList())

/** صفحة كاملة بعنوان وزر رجوع وقايمة قابلة للتمرير. */
@Composable fun Page(title: String, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onBack) { Text("‹ رجوع") }; Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f)) }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}
@Composable fun Kv(label: String, value: String, color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) { Text(label, style = MaterialTheme.typography.bodyMedium); Text(value, style = MaterialTheme.typography.titleMedium, color = color) } }
@Composable fun Tile(title: String, sub: String = "", trailing: String = "", onClick: (() -> Unit)? = null) {
    val c = accentFor(title)
    Card(Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)) {
        Row(Modifier.padding(start = 12.dp, end = 16.dp, top = 14.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(width = 4.dp, height = 30.dp).background(c, androidx.compose.foundation.shape.RoundedCornerShape(3.dp)))
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleMedium); if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (trailing.isNotEmpty()) Text(trailing, style = MaterialTheme.typography.titleMedium, color = c) } } }

/** لون ثابت لكل عنوان: نفس الكارت بيفضل بنفس اللون في كل مرة، فالعين بتعرف المكان بسرعة. */
@Composable fun accentFor(key: String): androidx.compose.ui.graphics.Color {
    val palette = listOf(Ink.debt, Ink.trust, Ink.jam, Ink.goal, Ink.invest, Ink.bill, Ink.zakat, Ink.tool, Ink.income, Ink.transfer, Ink.warn, Ink.info, Ink.expense)
    var h = 0
    for (ch in key) h = h * 31 + ch.code
    return palette[Math.floorMod(h, palette.size)]
}
@Composable fun Big(text: String, onClick: () -> Unit, tonal: Boolean = false, enabled: Boolean = true) {
    if (tonal) FilledTonalButton(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled) { Text(text) } else Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = enabled) { Text(text) } }
@Composable fun Note(text: String) { Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
@Composable fun Prog(frac: Double) { LinearProgressIndicator(progress = { frac.toFloat().coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().heightIn(min = 8.dp)) }
@Composable fun Seg(options: List<Pair<String, String>>, sel: String, onSel: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { options.forEach { (k, n) -> FilterChip(sel == k, { onSel(k) }, label = { Text(n) }) } } }
fun pctOf(a: Double, b: Double) = if (b > 0) a / b else 0.0
fun txLine(t: J): String { val k = mapOf("in" to "دخل", "out" to "مصروف", "move" to "تحويل", "tin" to "أمانة", "tout" to "أمانة", "dnew" to "دين", "dpay" to "دين", "jpay" to "جمعية", "jget" to "جمعية", "iout" to "استثمار", "iin" to "استثمار", "adj" to "تسوية")[str(t["t"])] ?: str(t["t"])
    return k + " · " + fmt(num(t["amt"])) + (if (str(t["cat"]).isNotEmpty()) " · " + str(t["cat"]) else "") + (if (str(t["note"]).isNotEmpty()) " · " + str(t["note"]) else "") + " · " + str(t["ts"]).take(16).replace('T', ' ') }

private val AR_MONTHS = listOf("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر")

/** وقت الحركة بالعربي: النهارده/امبارح + الساعة، أو التاريخ لو أقدم. */
fun txTimeAr(ts: String, now: java.time.LocalDateTime = java.time.LocalDateTime.now()): String {
    val d = runCatching { java.time.LocalDateTime.parse(ts.take(16)) }.getOrNull() ?: return ts.replace('T', ' ')
    val day = d.toLocalDate()
    val hh = when { d.hour == 0 -> "12"; d.hour > 12 -> (d.hour - 12).toString(); else -> d.hour.toString() }
    val clock = hh + ":" + d.minute.toString().padStart(2, '0') + (if (d.hour < 12) " ص" else " م")
    return when (day) {
        now.toLocalDate() -> "النهارده " + clock
        now.toLocalDate().minusDays(1) -> "امبارح " + clock
        else -> day.dayOfMonth.toString() + " " + AR_MONTHS[day.monthValue - 1] + " · " + clock
    }
}

