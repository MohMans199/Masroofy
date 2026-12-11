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

/**
 * عنوان الحركة: بيوصف اللي حصل، والشارة بتصنّفه بس — فمفيش كلمة مكررة بينهم.
 * عمره ما بيرجّع مفتاح خام ولا فاضي: أي نوع مش معروف بيبقى «حركة أخرى».
 */
fun txTitle(l: Ledger, t: Tx): String {
    val accName = { id: String -> l.accounts.firstOrNull { it.id == id }?.name ?: "—" }
    val trustName = { id: String -> l.trusts.firstOrNull { it.id == id }?.name ?: "—" }
    val debt = l.debts.firstOrNull { it.id == t.ref }
    return when (t.type) {
        TxType.MOVE -> "من ${accName(t.acc)} إلى ${accName(t.to)}"
        TxType.ADJ -> t.reason.ifBlank { "تصحيح رصيد" }
        TxType.TRUST_IN -> if (l.trusts.none { it.id == t.ref }) "أمانة محذوفة"
            else if (t.kind == "refill") "رجّعت لـ" + trustName(t.ref) else "استلمت من " + trustName(t.ref)
        TxType.TRUST_OUT -> if (l.trusts.none { it.id == t.ref }) "أمانة محذوفة" else when (t.kind) {
            "return" -> "سلّمت لـ" + trustName(t.ref)
            "borrow" -> "سحبت من " + trustName(t.ref) + " لنفسي"
            else -> "صرفت من " + trustName(t.ref)
        }
        TxType.DEBT_NEW -> if (debt == null) "دين محذوف" else (if (debt.dir == DebtDir.FOR_ME) "سلّفت " else "استلفت من ") + debt.who.ifBlank { "حد" }
        TxType.DEBT_PAY -> if (debt == null) "دين محذوف" else (if (debt.dir == DebtDir.FOR_ME) "تحصيل من " else "سدّدت لـ") + debt.who.ifBlank { "حد" }
        TxType.JAM_PAY -> t.note.ifBlank { "قسط الشهر" }
        TxType.JAM_GET -> t.note.ifBlank { "قبض" }
        TxType.INV_OUT -> t.note.ifBlank { "شراء" }
        TxType.INV_IN -> t.note.ifBlank { "بيع" }
        TxType.IN -> t.cat.ifBlank { t.note }.ifBlank { "دخل" }
        TxType.OUT -> t.cat.ifBlank { t.note }.ifBlank { "صرف" }
        TxType.UNKNOWN -> "حركة أخرى"
    }
}

/** الشارة: تصنيف بس، ومفيش شارة لو العنوان بيقول نفس الحكاية. */
fun txTag(t: Tx): String = when (t.type) {
    TxType.MOVE -> "تحويل"
    TxType.ADJ -> "تسوية"
    TxType.TRUST_IN, TxType.TRUST_OUT -> "أمانة"
    TxType.DEBT_NEW, TxType.DEBT_PAY -> "دين"
    TxType.JAM_PAY, TxType.JAM_GET -> "جمعية"
    TxType.INV_OUT, TxType.INV_IN -> "استثمار"
    else -> ""
}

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

