package dev.masroofy.core

/** اختبار تعديل الحركة (Actions.editTx) + سيناريوهات جهازين أوفلاين على نفس الحركة (تعديل/تعديل، تعديل/حذف، تعديل متتابع). */
private var pass = 0
private var fail = 0
private fun chk(name: String, ok: Boolean, d: () -> String = { "" }) { if (ok) { pass++; println("PASS $name") } else { fail++; println("FAIL $name ${d().take(600)}") } }
private fun tx(id: String, amt: Double = 100.0) = linkedMapOf<String, Any?>("id" to id, "t" to "out", "ts" to "2026-12-03T10:00:00", "acc" to "a1", "amt" to amt, "cat" to "أكل", "note" to "غدا", "sg" to -1, "egp" to amt)
private class W { var t = 1000L; val clock = { ++t }; val remote = MemRemote()
    fun sync(d: MemLocal) = SyncCycle(d, remote, d.dev, "", clock).run()
    fun settle(vararg ds: MemLocal) { repeat(3) { ds.forEach { sync(it) } } } }
private fun amtOf(d: MemLocal, id: String) = d.snapshot("main").let { s -> @Suppress("UNCHECKED_CAST") ((s["txs"] as List<J>).firstOrNull { it["id"] == id })?.get("amt") }.let { WebSync.num(it) }
private fun fresh(w: W): Pair<MemLocal, MemLocal> { val a = MemLocal("A"); val b = MemLocal("B")
    a.addItem("main", "accounts", linkedMapOf("id" to "a1", "name" to "كاش", "type" to "cash", "unit" to "EGP", "open" to 0)); a.addTx("main", tx("t1"), w.clock()); w.settle(a, b); return a to b }

fun main() {
    // ---- الدالة نفسها
    val p = tx("t1").also { it["u"] = 5000.0; it["h"] = listOf(4000.0) }
    val e = Actions.editTx(p, 250.0, "مواصلات", "  تاكسي ", 9000L)
    chk("E1 المبلغ والبند والملاحظة", e["amt"] == 250.0 && e["cat"] == "مواصلات" && e["note"] == "تاكسي")
    chk("E2 egp متناسب", WebSync.num(e["egp"]) == 250.0)
    chk("E3 u اتزود و h فيه القديم", WebSync.num(e["u"]).toLong() == 9000L && (e["h"] as List<*>).map { WebSync.num(it).toLong() }.last() == 5000L)
    chk("E4 u أكبر من السابق حتى لو الساعة قديمة", WebSync.num(Actions.editTx(p, 10.0, "أكل", "", 1L)["u"]).toLong() == 5001L)
    chk("E5 ملاحظة فاضية تتشال", !Actions.editTx(p, 10.0, "أكل", "  ", 9000L).containsKey("note"))
    chk("E6 التاريخ والحساب ثابتين", e["ts"] == p["ts"] && e["acc"] == p["acc"] && e["id"] == p["id"])
    chk("E7 الأصل ما اتغيرش", p["amt"] == 100.0 && p["note"] == "غدا")
    chk("E8 مبلغ صفر مرفوض", runCatching { Actions.editTx(p, 0.0, "x", "", 1L) }.isFailure)
    chk("E9 غير دخل/مصروف مرفوض", runCatching { Actions.editTx(linkedMapOf("id" to "x", "t" to "move", "amt" to 5.0), 6.0, "", "", 1L) }.isFailure)
    chk("E10 egp بسعر صرف (دولار 50)", WebSync.num(Actions.editTx(linkedMapOf("id" to "x", "t" to "out", "amt" to 10.0, "egp" to 500.0), 20.0, "", "", 1L)["egp"]) == 1000.0)

    // ---- تعديل متتابع: A يعدّل، B يستلم من غير تعارض
    run { val w = W(); val (a, b) = fresh(w)
        a.editTx("main", "t1", { m -> m.putAll(Actions.editTx(m, 120.0, "أكل", "غدا", w.clock())) }, w.clock()); w.settle(a, b)
        chk("S1 B استلم التعديل", amtOf(b, "t1") == 120.0 && amtOf(a, "t1") == 120.0 && b.conflicts.isEmpty()) { b.snapshot("main").toString() } }

    // ---- تعديلين أوفلاين على نفس الحركة: تقارب + الأحدث يكسب + مفيش تكرار
    run { val w = W(); val (a, b) = fresh(w)
        b.editTx("main", "t1", { m -> m.putAll(Actions.editTx(m, 300.0, "أكل", "B", w.clock())) }, w.clock())
        a.editTx("main", "t1", { m -> m.putAll(Actions.editTx(m, 777.0, "أكل", "A", w.clock())) }, w.clock())
        w.settle(a, b)
        chk("C1 الجهازين اتطابقوا", WebSync.jeq(a.snapshot("main"), b.snapshot("main"))) { a.snapshot("main").toString() + " | " + b.snapshot("main") }
        chk("C2 الأحدث (A) كسب بدون فقد الحركة", amtOf(a, "t1") == 777.0 && a.allTxIds("main") == listOf("t1"))
        chk("C3 التعارض اتسجل للمراجعة", a.conflicts.size + b.conflicts.size >= 1) }

    // ---- تعديل مقابل حذف
    run { val w = W(); val (a, b) = fresh(w)
        a.editTx("main", "t1", { m -> m.putAll(Actions.editTx(m, 55.0, "أكل", "", w.clock())) }, w.clock()); b.delTx("main", "t1")
        w.settle(a, b)
        chk("D1 الجهازين اتطابقوا بعد تعديل/حذف", WebSync.jeq(a.snapshot("main"), b.snapshot("main"))) { a.snapshot("main").toString() + " | " + b.snapshot("main") }
        chk("D2 الحذف محترم (مفيش رجوع)", a.allTxIds("main").isEmpty() && b.allTxIds("main").isEmpty()) }

    // ---- تعديل أوفلاين ثم مزامنة متكررة: مفيش تكرار ولا تغيير
    run { val w = W(); val (a, b) = fresh(w)
        a.editTx("main", "t1", { m -> m.putAll(Actions.editTx(m, 99.0, "أكل", "x", w.clock())) }, w.clock())
        repeat(4) { w.settle(a, b) }
        chk("R1 تكرار المزامنة ثابت", amtOf(b, "t1") == 99.0 && b.allTxIds("main") == listOf("t1") && WebSync.jeq(a.snapshot("main"), b.snapshot("main"))) }

    println("EditTx: pass=$pass fail=$fail"); if (fail > 0) kotlin.system.exitProcess(1)
}
