package dev.masroofy.core

import java.time.LocalDate
private var pass = 0; private var fail = 0
private fun chk(n: String, ok: Boolean, d: () -> String = { "" }) { if (ok) pass++ else { fail++; println("FAIL $n ${d().take(300)}") } }
fun main() {
    val today = LocalDate.of(2026, 12, 10)
    val a = Account("a", "كاش", AccountType.CASH, 10000.0)
    fun o(id: String, ts: String, amt: Double, cat: String) = Tx(id, TxType.OUT, ts, acc = "a", amt = amt, cat = cat, egp = amt)
    val txs = listOf(o("1", "2026-12-02T10:00", 600.0, "أكل وشرب"), o("2", "2026-12-03T10:00", 900.0, "مواصلات"), o("3", "2026-11-05T10:00", 300.0, "مواصلات"), o("4", "2026-12-10T08:00", 100.0, "أكل وشرب"),
        Tx("5", TxType.IN, "2026-12-01T09:00", acc = "a", amt = 5000.0, cat = "شغل / مرتب", egp = 5000.0))
    val l = Ledger(listOf(a), txs)
    chk("A1 monthSpend", near(Advisor.monthSpend(l.txs, "أكل وشرب", "2026-12"), 700.0))
    val al = Advisor.budgetAlerts(mapOf("أكل وشرب" to 700.0, "مواصلات" to 1000.0, "صحة" to 500.0), l.txs, "2026-12")
    chk("A2 تنبيهات الميزانية: 100% bad و90% warn", al.any { it.level == "bad" && it.text.contains("أكل وشرب") } && al.any { it.level == "warn" && it.text.contains("مواصلات") } && al.size == 2) { "$al" }
    val ans = { q: String -> Advisor.answer(q, l, listOf("أكل وشرب", "مواصلات"), listOf("شغل / مرتب"), mapOf("أكل وشرب" to 700.0), today) }
    chk("A3 صرفت كام على المواصلات", ans("صرفت كام على المواصلات الشهر ده؟").contains("900") && ans("صرفت كام على المواصلات الشهر ده؟").contains("300"))
    chk("A4 رصيدي كام", ans("رصيدي كام؟").contains("13,100")) { ans("رصيدي كام؟") }
    chk("A5 أكتر بند", ans("إيه أكتر بند صرفت فيه؟").contains("مواصلات"))
    chk("A6 مقارنة بالشهر اللي فات", ans("إيه اللي زاد عن الشهر اللي فات؟").contains("مواصلات") && ans("إيه اللي زاد عن الشهر اللي فات؟").contains("200%")) { ans("إيه اللي زاد عن الشهر اللي فات؟") }
    chk("A7 ميزانية", ans("هل أنا ملتزم بالميزانية؟").contains("700") && ans("هل أنا ملتزم بالميزانية؟").contains("100%"))
    chk("A8 صرفت النهارده", ans("صرفت كام النهارده؟").contains("100"))
    chk("A9 سؤال مش مفهوم", ans("بلا بلا").contains("مش فاهم"))
    val f = Advisor.forecast(l, today, 0.0); chk("A10 توقع: متوسط 160/يوم و21 يوم باقي", near(f.avg, 160.0) && f.left == 21 && near(f.projOut, 1600.0 + 160.0 * 21)) { "$f" }
    val alr = Advisor.alerts(l, emptyList(), emptyList(), emptyList(), mapOf("أكل وشرب" to 700.0), today, 3, null)
    chk("A11 تنبيه تعديلات معلّقة + ترتيب الأخطر الأول", alr.first().level == "bad" && alr.any { it.kind == "sync" })
    println("Advisor: pass=$pass fail=$fail"); if (fail > 0) System.exit(1)
}
