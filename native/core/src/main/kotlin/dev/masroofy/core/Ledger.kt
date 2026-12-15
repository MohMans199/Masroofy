package dev.masroofy.core

import kotlin.math.abs
import kotlin.math.round

/** منطق الحسابات. نسخة مطابقة لمنطق مصروفي 1.6.1 (deltaFor / balance / netWorth). بدون أي اعتماد على Android. */
class Ledger(val accounts: List<Account>, txs: List<Tx>, val debts: List<Debt> = emptyList(), val trusts: List<Trust> = emptyList(),
             val priceBook: Rates = Rates.EMPTY,
             /** صافي الجمعيات وقيمة الاستثمارات الحالية (من Items) — بيدخلوا في صافي الثروة زي الموقع. */
             val jamsNet: Double = 0.0, val invValue: Double = 0.0) {
    fun rates(a: Account) = priceBook.rateOf(a)
    val txs: List<Tx> = txs.filter { !it.deleted }

    fun deltaFor(t: Tx, a: Account): Double {
        var d = 0.0
        if (t.type == TxType.MOVE) {
            if (t.acc == a.id) d -= t.amt
            if (t.to == a.id) d += (t.amt2 ?: t.amt)
        } else if (t.acc == a.id) d += t.sign * t.amt
        if (t.kind == "borrow" && t.to == a.id) d += t.amt
        if (t.kind == "refill" && t.from == a.id) d -= t.amt
        return d
    }

    private fun r3(x: Double) = round(x * 1000) / 1000
    fun balance(a: Account): Double = r3(a.open + txs.sumOf { deltaFor(it, a) })
    fun valueEgp(a: Account) = balance(a) * rates(a)
    private fun accsVal(f: (Account) -> Boolean) = accounts.filter(f).sumOf { valueEgp(it) }

    /** الإجمالي = الفلوس بس: حسابات الجنيه (كاش/بنك/محفظة/لدى الغير/غيرها) — مجموع مباشر بدون تقدير.
     *  الذهب بيتحسب بالجرام في قسم لوحده، والعملات الأجنبية بحسابها، ومش بيدخلوا في الإجمالي. */
    fun holdTotal() = accsVal { it.unit == "EGP" }

    /** الذهب بالجرام: مجموع كل عيار لوحده (21 افتراضي لو العيار مش متسجل). */
    fun goldByKarat(): List<Pair<Int, Double>> =
        accounts.filter { it.unit == "g" && !it.archived }
            .groupBy { if (it.karat == 0) 21 else it.karat }
            .map { (k, list) -> k to r3(list.sumOf { balance(it) }) }
            .filter { it.second != 0.0 }
            .sortedByDescending { it.first }

    fun goldGrams() = r3(accounts.filter { it.unit == "g" && !it.archived }.sumOf { balance(it) })
    fun liquidAll() = accsVal { it.type.liquid }
    /** أمانات موجودة داخل حسابات (تتخصم من السيولة المتاحة). */
    fun trustInAcc(): Double =
        maxOf(0.0, txs.filter { (it.type == TxType.TRUST_IN || it.type == TxType.TRUST_OUT) && it.acc.isNotEmpty() }.sumOf { it.sign * it.amt })
    fun liquidMine() = maxOf(0.0, liquidAll() - trustInAcc())
    fun heldWithOthers() = accsVal { it.type == AccountType.WITHP }

    data class TrustStats(val rec: Double, val spent: Double, val ret: Double, val left: Double, val borrowed: Double, val aside: Double, val physical: Double)
    fun trustStats(tr: Trust): TrustStats {
        var rec = 0.0; var spent = 0.0; var ret = 0.0; var bor = 0.0; var ref = 0.0; var aside = 0.0
        for (t in txs) {
            if (t.ref != tr.id) continue
            if (t.type == TxType.TRUST_IN) { if (t.kind == "refill") ref += t.amt else rec += t.amt }
            else if (t.type == TxType.TRUST_OUT) { when (t.kind) { "return" -> ret += t.amt; "borrow" -> bor += t.amt; else -> spent += t.amt } }
            if ((t.type == TxType.TRUST_IN || t.type == TxType.TRUST_OUT) && t.acc.isEmpty()) aside += t.sign * t.amt
        }
        val borrowed = maxOf(0.0, bor - ref)
        return TrustStats(rec, spent, ret, rec - spent - ret, borrowed, aside, rec - spent - ret - borrowed)
    }
    /** الأمانة خلصت: رصيدها وصل صفر ومفيش سلفة معلقة عليها (اتسددت فعلًا). */
    fun trustSettled(id: String): Boolean { val s = trustStats(Trust(id, "")); return s.rec > 0 && s.left <= 0.5 && s.borrowed <= 0.5 }
    /** تاريخ آخر حركة على الأمانة = وقت إقفالها (فاضي لو مفيش حركات). */
    fun trustClosedAt(id: String): String = txs.filter { it.ref == id }.maxOfOrNull { it.ts } ?: ""
    fun trustLeftTotal() = trusts.sumOf { maxOf(0.0, trustStats(it).left) }
    fun trustAsideTotal() = trusts.sumOf { trustStats(it).aside }

    data class DebtStats(val paid: Double, val left: Double)
    fun debtStats(d: Debt): DebtStats {
        val paid = txs.filter { it.ref == d.id && it.type == TxType.DEBT_PAY }.sumOf { it.amt }
        return DebtStats(paid, maxOf(0.0, d.principal - paid))
    }
    fun owedToMe() = debts.filter { it.dir == DebtDir.FOR_ME }.sumOf { debtStats(it).left }
    fun iOwe() = debts.filter { it.dir == DebtDir.ON_ME }.sumOf { debtStats(it).left }

    /** صافي الثروة: نفس معادلة الموقع (حسابات + أمانات مع الشخص − أمانات للغير + ليّا − عليّا + صافي الجمعيات + الاستثمارات). */
    fun netWorth() = holdTotal() + trustAsideTotal() - trustLeftTotal() + owedToMe() - iOwe() + jamsNet + invValue

    data class Flow(val income: Double, val expense: Double) {
        val saved get() = income - expense
        val savingPct get() = if (income > 0) round(saved / income * 100).toInt() else 0
    }
    /** الدخل والمصروف: in/out فقط. التحويلات والتسويات والأمانات والديون خارج الحساب. */
    fun flow(filter: (Tx) -> Boolean = { true }): Flow {
        var i = 0.0; var o = 0.0
        for (t in txs) { if (!filter(t)) continue
            if (t.type == TxType.IN) i += t.egp else if (t.type == TxType.OUT) o += t.egp }
        return Flow(i, o)
    }

    data class Row(val tx: Tx, val delta: Double, val balanceAfter: Double)
    /** كشف الحساب: الرصيد بعد كل حركة بالترتيب الزمني. */
    fun statement(a: Account): List<Row> {
        var b = a.open
        return txs.filter { deltaFor(it, a) != 0.0 || it.acc == a.id || it.to == a.id }.sortedWith(compareBy({ it.ts }, { it.id })).map {
            val d = deltaFor(it, a); b += d; Row(it, d, r3(b)) }
    }
    fun totalIn(a: Account) = statement(a).filter { it.delta > 0 }.sumOf { it.delta }
    fun totalOut(a: Account) = -statement(a).filter { it.delta < 0 }.sumOf { it.delta }

    fun statementCsv(a: Account): String {
        fun q(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        val sb = StringBuilder("﻿التاريخ,النوع,البيان,داخل,خارج,الرصيد بعد\n")
        sb.append("${q("")},${q("رصيد افتتاحي")},${q("")},,,${a.open}\n")
        for (r in statement(a)) sb.append("${q(r.tx.ts)},${q(r.tx.type.key)},${q(r.tx.note)},${if (r.delta > 0) r.delta else ""},${if (r.delta < 0) abs(r.delta) else ""},${r.balanceAfter}\n")
        return sb.toString()
    }

    /** أثر عملية قبل التأكيد: الرصيد قبل → بعد لكل حساب متأثر. */
    fun preview(t: Tx): List<Triple<Account, Double, Double>> =
        accounts.filter { deltaFor(t, it) != 0.0 }.map { val b = balance(it); Triple(it, b, r3(b + deltaFor(t, it))) }
}
