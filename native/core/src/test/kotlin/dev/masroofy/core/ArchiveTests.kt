package dev.masroofy.core

import java.time.LocalDate
private var apass = 0; private var afail = 0
private fun achk(n: String, ok: Boolean, d: () -> String = { "" }) { if (ok) apass++ else { afail++; println("FAIL $n ${d().take(300)}") } }
private fun anear(a: Double, b: Double) = Math.abs(a - b) < 0.0001

/** قاعدة الـ30 يوم (أرشيف البنود اللي خلصت) — نفس منطق الموقع 1.6.7. */
fun main() {
    val today = LocalDate.of(2026, 12, 15)
    achk("A6 closed today is recent", Items.archRecent("2026-12-15T10:00", today))
    achk("A7 closed 29 days ago is still recent", Items.archRecent("2026-11-16T10:00", today))
    achk("A8 closed 31 days ago is old", !Items.archRecent("2026-11-14T10:00", today))
    achk("A9 no closing date stays visible", Items.archRecent("", today))
    achk("A10 date-only form works", !Items.archRecent("2026-11-01", today) && Items.archRecent("2026-12-01", today))
    achk("A10b exactly 30 days is still recent", Items.archRecent("2026-11-15T23:00", today))

    val txs: List<J> = listOf(
        mapOf("id" to "t1", "ref" to "d1", "ts" to "2026-12-01T10:00", "t" to "dpay", "amt" to 500),
        mapOf("id" to "t2", "ref" to "d1", "ts" to "2026-12-09T09:00", "t" to "dpay", "amt" to 500),
        mapOf("id" to "t3", "ref" to "x9", "ts" to "2026-12-14T09:00", "t" to "dpay", "amt" to 100))
    achk("A11 closedAt = last movement", Items.closedAt(txs, "d1") == "2026-12-09T09:00") { Items.closedAt(txs, "d1") }
    achk("A12 closedAt with no movements", Items.closedAt(txs, "zz") == "")

    val bill: J = mapOf("id" to "b1", "name" to "قسط", "amt" to 1200, "day" to 20, "start" to "2026-10", "months" to 3)
    val btx: List<J> = listOf(
        mapOf("id" to "bp1", "ref" to "b1", "mk" to "2026-10", "ts" to "2026-10-20T10:00"),
        mapOf("id" to "bp2", "ref" to "b1", "mk" to "2026-11", "ts" to "2026-11-20T10:00"),
        mapOf("id" to "bp3", "ref" to "b1", "mk" to "2026-12", "ts" to "2026-12-20T10:00"))
    achk("A13 finished bill has no next installment", Items.billNext(bill, btx, today) == null)
    achk("A14 billClosedAt = last payment", Items.billClosedAt(bill, btx) == "2026-12-20T10:00") { Items.billClosedAt(bill, btx) }
    achk("A15 billClosedAt fallback = last month due", Items.billClosedAt(bill, emptyList()) == "2026-12-20") { Items.billClosedAt(bill, emptyList()) }

    val goal: J = mapOf("id" to "g1", "name" to "لابتوب", "target" to 20000, "deadline" to "",
        "adds" to listOf(mapOf("amt" to 12000, "ts" to "2026-11-05T10:00"), mapOf("amt" to 9000, "ts" to "2026-12-12T10:00")))
    achk("A16 goalClosedAt = add that reached the target", Items.goalClosedAt(goal) == "2026-12-12T10:00") { Items.goalClosedAt(goal) }

    val jam: J = mapOf("id" to "j1", "name" to "جمعية", "monthly" to 500, "months" to 5, "start" to "2025-03",
        "payDay" to 1, "myTurn" to 2, "payout" to 2500, "payoutDay" to 1)
    val jtx: List<J> = (1..5).map { mapOf("id" to "jp$it", "ref" to "j1", "t" to "jpay", "idx" to it, "amt" to 500, "ts" to "2026-11-01T10:00") }
    achk("A17 jam paid in full but not collected yet is still active", !Items.jamFinished(jam, jtx))
    achk("A18 jam finished after the payout", Items.jamFinished(jam, jtx + mapOf("id" to "jg", "ref" to "j1", "t" to "jget", "amt" to 2500, "ts" to "2026-11-02T10:00")))

    /* الأرشيف عرض بس: البند المقفول بيفضل في البيانات وبيتحسب في الإجماليات. */
    val a = Account("a", "كاش", AccountType.CASH, 2000.0)
    val d1 = Debt("d1", "سارة", DebtDir.FOR_ME, 1500.0)
    val pay = Tx(id = "p1", type = TxType.DEBT_PAY, ts = "2026-12-11T10:00", acc = "a", amt = 1500.0, egp = 1500.0, sg = 1, ref = "d1")
    val l0 = Ledger(listOf(a), emptyList(), debts = listOf(d1))
    val l1 = Ledger(listOf(a), listOf(pay), debts = listOf(d1))
    achk("A19 before settling the debt counts 1500", anear(l0.owedToMe(), 1500.0)) { "${l0.owedToMe()}" }
    achk("A20 after settling the active total is 0 but the debt is still stored", anear(l1.owedToMe(), 0.0) && l1.debts.size == 1) { "${l1.owedToMe()} ${l1.debts.size}" }
    achk("A21 the settled debt's closing date is its last payment", Items.closedAt(txs, "d1") == "2026-12-09T09:00" && Items.archRecent(Items.closedAt(txs, "d1"), today))
    /* الفلوس اللي دخلت الحساب لسه موجودة (2000 + 1500) — المقفول بيتشال من العرض بس. */
    achk("A22 cash after settling still counts, nothing deleted", anear(l1.holdTotal(), 3500.0)) { "${l1.holdTotal()}" }
    println("Archive: pass=$apass fail=$afail"); if (afail > 0) System.exit(1)
}
