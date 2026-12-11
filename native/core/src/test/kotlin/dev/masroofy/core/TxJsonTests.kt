package dev.masroofy.core
private var pass = 0; private var fail = 0
private fun chk(n: String, ok: Boolean, d: () -> String = { "" }) { if (ok) { pass++; println("PASS $n") } else { fail++; println("FAIL $n ${d().take(300)}") } }
fun main() {
    val t = Tx("t1", TxType.MOVE, "2026-05-01T10:00:00", acc = "a", to = "b", amt = 100.0, amt2 = 2.0, egp = 0.0, note = "ن")
    val j = TxJson.toJ(t)
    chk("J1 صيغة الموقع: الفاضي بيتشال", !j.containsKey("from") && !j.containsKey("kind") && j["t"] == "move" && j["to"] == "b" && j["sg"] == -1)
    chk("J2 رحلة ذهاب وعودة", TxJson.fromJ(j)!!.let { it.id == "t1" && it.type == TxType.MOVE && it.amt2 == 2.0 && it.note == "ن" })
    val a = TxJson.touch(TxJson.toJ(t), null, 5000L)
    chk("J3 touch أول مرة: u=now و h فاضي", a["u"] == 5000L && (a["h"] as List<*>).isEmpty())
    val b = TxJson.touch(TxJson.toJ(t), a, 4000L)
    chk("J4 touch: u لا يرجع للخلف (prev+1) و h فيها السابق", b["u"] == 5001L && b["h"] == listOf(5000L))
    var p: J = a; repeat(12) { p = TxJson.touch(TxJson.toJ(t), p, 1L) }
    chk("J5 h أقصى 8", (p["h"] as List<*>).size == 8)
    val withExtra = LinkedHashMap(a).also { it["restoredFrom"] = "x"; it["kind"] = "borrow" }
    val patched = TxJson.patch(withExtra, t.copy(note = "جديد"), 9000L)
    chk("J6 patch بيحافظ على الحقول التانية وبيشيل المتشالة", patched["restoredFrom"] == "x" && !patched.containsKey("kind") && patched["note"] == "جديد" && patched["u"] == 9000L)
    // النوع المجهول بيتحفظ باسم «حركة أخرى» بدل ما يختفي، وبإشارة صفر فمش بيأثر على أي رصيد
    chk("J7 نوع مجهول = UNKNOWN مش null", TxJson.fromJ(mapOf("id" to "x", "t" to "zzz", "amt" to 1))?.let { it.type == TxType.UNKNOWN && it.sign == 0 } == true)
    // أي حركة بنكتبها لازم الموقع يقراها: نفس CloudMapper
    val im = CloudMapper.parse(mapOf("state" to mapOf("accounts" to emptyList<Any?>()), "m-2026-05" to mapOf("txs" to listOf(a))))
    chk("J8 الموقع/CloudMapper يقرا اللي كتبناه", im.txs.size == 1 && im.txs[0].amt == 100.0 && im.txs[0].u == 5000L)
    println("TxJson: pass=$pass fail=$fail"); if (fail > 0) System.exit(1)
}
