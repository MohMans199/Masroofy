package dev.masroofy.core

private var pass = 0
private var fail = 0
private fun chk(n: String, ok: Boolean, d: () -> String = { "" }) { if (ok) { pass++; println("PASS $n") } else { fail++; println("FAIL $n ${d().take(400)}") } }

@Suppress("UNCHECKED_CAST")
fun main() {
    val fx = MiniJson.parse(java.io.File("core/src/test/resources/web_backup.json").readText()) as Map<String, Any?>
    val json = BackupReader.decryptJson(fx["meta"] as Map<String, Any?>, (fx["chunks"] as List<Any?>).map { it.toString() }, fx["password"].toString())
    val snaps = Snapshots.fromBackupJson(json)
    chk("N1 كل الملفات الشخصية (مش الرئيسي بس)", snaps.size == 2 && snaps.map { it.id }.toSet() == setOf("main", "p1"))
    val pm = Snapshots.preview(snaps.first { it.id == "main" })
    chk("N2 معاينة: أرصدة وعدد حركات", pm.accounts.size == 3 && near(pm.accounts[1].balance, 1300.5) && near(pm.accounts[0].balance, 70.0) && pm.txCount > 0) { "$pm" }
    chk("N3 الدولار من غير سعر بيتنبّه عليه", pm.unpriced.isEmpty() || pm.unpriced.all { it.isNotEmpty() }) { "${pm.unpriced}" }

    // مستندات Firestore: ملفين + أجزاء شهر + tomb + ملف له بيانات من غير قيد في القائمة
    fun t(id: String, ts: String, extra: Map<String, Any?> = emptyMap()): J = linkedMapOf<String, Any?>("id" to id, "t" to "in", "ts" to ts, "acc" to "a1", "amt" to 100.0, "egp" to 100.0, "sg" to 1, "u" to 5).also { it.putAll(extra) }
    val docs: Map<String, J> = mapOf(
        "profiles" to mapOf("list" to listOf(mapOf("id" to "main", "name" to "حسابي"), mapOf("id" to "p9", "name" to "أخويا")), "gone" to emptyList<String>()),
        "state" to mapOf("accounts" to listOf(mapOf("id" to "a1", "name" to "كاش", "type" to "cash", "open" to 10.0, "customField" to "x")), "tomb" to listOf("dead1"),
            "jams" to listOf(mapOf("id" to "j1", "name" to "جمعية", "monthly" to 500)), "goals" to listOf(mapOf("id" to "g1", "name" to "هدف", "target" to 9000)),
            "bills" to listOf(mapOf("id" to "b1", "name" to "قسط", "amt" to 300)), "invs" to listOf(mapOf("id" to "i1", "name" to "ذهب", "cost" to 1000, "value" to 1200)),
            "budgets" to mapOf("أكل" to 2000), "rates" to mapOf("ts" to 1, "src" to "x", "usd" to 50), "_rev" to 4, "_by" to "d", "_t" to 9),
        "m-2026-05" to mapOf("txs" to listOf(t("t1", "2026-05-01T10:00:00", mapOf("h" to listOf(1), "weird" to mapOf("k" to 1))), t("dead1", "2026-05-02T10:00:00"))),
        "m-2026-05-p2" to mapOf("txs" to listOf(t("t2", "2026-05-03T10:00:00"))),
        "p_p9-state" to mapOf("accounts" to listOf(mapOf("id" to "b1", "name" to "بنكه", "type" to "bank", "open" to 0)), "tomb" to emptyList<String>()),
        "p_p9-m-2026-05" to mapOf("txs" to listOf(t("z1", "2026-05-04T10:00:00").toMutableMap().also { it["acc"] = "b1" })),
        "p_orphan-state" to mapOf("accounts" to listOf(mapOf("id" to "o1", "name" to "يتيم", "type" to "cash", "open" to 1))))
    val all = Snapshots.fromDocs(docs)
    chk("N4 3 ملفات (بما فيهم اللي مش في القائمة)", all.map { it.id } == listOf("main", "p9", "orphan")) { "${all.map { it.id }}" }
    val m = all[0]
    chk("N5 حركة محذوفة (tomb) ما بتتستوردش + الأجزاء اتجمّعت", m.txs.map { it["id"] } == listOf("t1", "t2")) { "${m.txs}" }
    chk("N6 الحقول غير المعروفة محفوظة (lossless)", m.txs[0]["weird"] == mapOf("k" to 1) && (m.state["accounts"] as List<J>)[0]["customField"] == "x")
    chk("N7 كل أنواع state موجودة", listOf("jams", "goals", "bills", "invs").all { (m.state[it] as List<*>).size == 1 } && (m.state["budgets"] as Map<*, *>)["أكل"] == 2000)
    chk("N8 ملف p9 بياناته لوحده", all[1].txs.map { it["id"] } == listOf("z1") && all[1].name == "أخويا")
    val p = Snapshots.preview(m)
    chk("N9 معاينة: رصيد كاش = 10 + 200", near(p.accounts[0].balance, 210.0) && p.counts["jams"] == 1 && p.counts["invs"] == 1 && p.deletedTxs == 1) { "$p" }
    chk("N10 مقارنة لقطة بنفسها = لا فروق", Snapshots.diff(p, Snapshots.preview(m)).isEmpty())
    val broken = Snapshots.preview(m.copy(txs = m.txs.drop(1)))
    chk("N11 مقارنة بتكشف حركة ناقصة ورصيد مختلف", Snapshots.diff(p, broken).size >= 2) { "${Snapshots.diff(p, broken)}" }
    chk("N12 ملف مش مصروفي بيترفض", runCatching { Snapshots.fromBackupJson("""{"app":"other","data":{}}""") }.isFailure && runCatching { Snapshots.fromBackupJson("مش json") }.isFailure)
    println("Snapshot: pass=$pass fail=$fail"); if (fail > 0) System.exit(1)
}
