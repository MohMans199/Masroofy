package dev.masroofy.core

import java.time.LocalDate
private var pass = 0; private var fail = 0
private fun chk(n: String, ok: Boolean, d: () -> String = { "" }) { if (ok) pass++ else { fail++; println("FAIL $n ${d().take(400)}") } }
@Suppress("UNCHECKED_CAST") private fun m(x: Any?) = x as Map<String, Any?>
@Suppress("UNCHECKED_CAST") private fun l(x: Any?) = (x as? List<Any?>)?.map { m(it) } ?: emptyList()

/** مقارنة منطق Items بنتائج دوال الموقع الفعلية (web_items_cases.json مولّد بـ tools/gen_items.js بتاريخ ثابت 2026-12-05). */
fun main() {
    val today = LocalDate.of(2026, 12, 5)
    val raw = object {}.javaClass.getResourceAsStream("/web_items_cases.json")!!.readBytes().toString(Charsets.UTF_8)
    val cases = l(MiniJson.parse(raw))
    for ((n, c) in cases.withIndex()) {
        val inp = m(c["in"]); val out = m(c["out"]); val txs = l(inp["txs"]); val jams = l(inp["jams"]); val bills = l(inp["bills"]); val debts = l(inp["debts"]); val goals = l(inp["goals"]); val invs = l(inp["invs"])
        for (j in jams) { val e = m(m(out["jams"])[j["id"].toString()]); val s = Items.jamStats(j, txs)
            chk("jam#$n paid", near(s.paid, WebSync.num(e["paid"])) && s.np == WebSync.num(e["np"]).toInt() && near(s.got, WebSync.num(e["got"])) && near(s.payout, WebSync.num(e["payout"])) && near(s.leftToPay, WebSync.num(e["leftToPay"])) && s.received == (e["received"] == true)) { "$s $e" }
            chk("jam#$n idx", s.paidIdx.sorted() == (e["paidIdx"] as List<*>).map { WebSync.num(it).toInt() }) { "${s.paidIdx} ${e["paidIdx"]}" }
            chk("jam#$n payoutDate", Items.jamPayoutDate(j).toString() == e["payoutDate"]) { "${Items.jamPayoutDate(j)} ${e["payoutDate"]}" }
            val ds = (e["dates"] as List<*>); chk("jam#$n dates", ds.indices.all { Items.jamDate(j, it + 1).toString() == ds[it] }) { "$j" } }
        for (b in bills) { val e = out["bills"].let { m(it)[b["id"].toString()] } as? Map<String, Any?>; val r = Items.billNext(b, txs, today)
            chk("bill#$n", if (e == null) r == null else r != null && r.date.toString() == e["date"] && r.mk == e["mk"]) { "$b -> $r vs $e" } }
        for (g in goals) { val e = m(m(out["goals"])[g["id"].toString()]); val s = Items.goalStats(g, today)
            chk("goal#$n", near(s.saved, WebSync.num(e["saved"])) && near(s.left, WebSync.num(e["left"])) && s.monthsLeft == (e["mo"] as? Number)?.toInt() && ((s.needPerMonth == null && e["need"] == null) || (s.needPerMonth != null && e["need"] != null && near(s.needPerMonth!!, WebSync.num(e["need"]))))) { "$g $s $e" } }
        chk("jamsNet#$n", near(Items.jamsNet(jams, txs), WebSync.num(out["jamsNet"]))) { "${Items.jamsNet(jams, txs)} ${out["jamsNet"]}" }
        chk("invValue#$n", near(Items.invValue(invs), WebSync.num(out["invValue"]))) { "${Items.invValue(invs)} ${out["invValue"]}" }
        val left = { d: J -> maxOf(0.0, WebSync.num(d["principal"]) - txs.filter { it["ref"] == d["id"] && it["t"] == "dpay" }.sumOf { WebSync.num(it["amt"]) }) }
        val up = Items.upcoming(WebSync.num(out["days"]).toInt(), jams, debts, bills, txs, today, left); val eu = l(out["up"])
        for (cm in l(out["cal"])) { val y = WebSync.num(cm["y"]).toInt(); val mo = WebSync.num(cm["m"]).toInt() + 1; val exp = l(cm["ev"]); val got = Items.monthEvents(y, mo, jams, debts, bills, txs, today, left)
            chk("cal#$n $y-$mo size", got.size == exp.size) { "${got.size} vs ${exp.size}" }
            if (got.size == exp.size) got.forEachIndexed { i, e -> val x = exp[i]
                chk("cal#$n[$i]", e.date.toString() == x["date"] && e.title == x["t"] && e.sub == x["sub"] && near(e.amt, WebSync.num(x["amt"])) && e.sg == WebSync.num(x["sg"]).toInt() && e.id == x["id"] && e.done == (x["done"] == true)) { "$e $x" } } }
        chk("upcoming#$n size", up.size == eu.size) { "${up.size} vs ${eu.size}" }
        if (up.size == eu.size) up.forEachIndexed { i, ev -> val e = eu[i]
            chk("upcoming#$n[$i]", ev.date.toString() == e["date"] && ev.title == e["title"] && ev.sub == e["sub"] && near(ev.amt, WebSync.num(e["amt"])) && ev.id == e["id"] && ev.sg == WebSync.num(e["sg"]).toInt() && ev.late == (e["late"] == true)) { "$ev $e" } }
    }
    // نقطة تحقق مباشرة: صافي الثروة بيشمل الجمعيات والاستثمارات زي الموقع
    val a = Account("a", "كاش", AccountType.CASH, 1000.0)
    val base = Ledger(listOf(a), emptyList()).netWorth()
    val full = Ledger(listOf(a), emptyList(), jamsNet = 300.0, invValue = 700.0).netWorth()
    chk("netWorth includes jams+inv", near(full - base, 1000.0))
    val z = Items.zakat(100000.0, 5000.0, 3000.0)
    chk("zakat nisab", near(z.nisab, 255000.0) && z.due == 0.0 && near(Items.zakat(400000.0, 0.0, 3000.0).due, 10000.0))
    println("Items: cases=${cases.size} pass=$pass fail=$fail"); if (fail > 0) System.exit(1)
}
