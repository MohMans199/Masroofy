package dev.masroofy.core

import java.util.zip.GZIPInputStream

/**
 * اختبار تفاضلي: كل حالة اتولّدت وشغّلها كود الموقع الفعلي (tools/gen_diff.js يقتطعه من index.html)،
 * وهنا بنشغّل محرك Kotlin على نفس المدخلات ونقارن المخرجات: مستندات Firestore الناتجة، والبيانات المحلية بعد التبنّي، والتعارضات.
 */
private var pass = 0
private var fail = 0
private fun chk(name: String, ok: Boolean, detail: () -> String = { "" }) { if (ok) pass++ else { fail++; if (fail <= 15) println("FAIL $name ${detail().take(600)}") } }

@Suppress("UNCHECKED_CAST") private fun m(x: Any?) = x as Map<String, Any?>
@Suppress("UNCHECKED_CAST") private fun l(x: Any?) = (x as? List<Any?>) ?: emptyList()
private fun lm(x: Any?) = l(x).map { m(it) }
private fun noT(d: Map<String, Any?>?): Map<String, Any?>? = d?.filterKeys { it != "_t" }
private fun same(a: Any?, b: Any?) = WebSync.jeq(a, b)

fun main() {
    val raw = GZIPInputStream(object {}.javaClass.getResourceAsStream("/web_diff_cases.json.gz")!!).readBytes().toString(Charsets.UTF_8)
    val c = m(MiniJson.parse(raw))
    val base = "data/users/U/"

    lm(c["fields"]).forEachIndexed { i, k ->
        val got = WebSync.mergeFields(k["b"]?.let { m(it) }, m(k["l"]), m(k["r"]))
        chk("fields#$i", same(got, k["out"]) ) { "got=$got exp=${k["out"]}" }
    }
    lm(c["merge3"]).forEachIndexed { i, k ->
        val out = m(k["out"]); val got = WebSync.merge3(k["B"]?.let { m(it) }, m(k["L"]), m(k["R"]))
        chk("merge3.m#$i", same(got.m, out["m"])) { "got=${WebSync.stringify(got.m)}\nexp=${WebSync.stringify(out["m"])}" }
        chk("merge3.conf#$i", same(got.conf.map { it.toMap() }, out["conf"])) { "got=${got.conf.map { it.toMap() }} exp=${out["conf"]}" }
    }
    lm(c["mergeTxs"]).forEachIndexed { i, k ->
        val conf = ArrayList<WebSync.Conflict>(); val got = WebSync.mergeTxs(lm(k["local"]), lm(k["remote"]), l(k["tomb"]).map { it.toString() }.toSet(), conf)
        chk("mergeTxs.out#$i", same(got, k["out"])) { "got=$got exp=${k["out"]}" }
        chk("mergeTxs.conf#$i", same(conf.map { it.toMap() }, k["conf"])) { "got=${conf.map { it.toMap() }} exp=${k["conf"]}" }
    }
    lm(c["split"]).forEachIndexed { i, k ->
        val exp = m(k["out"])
        val got = try { mapOf("parts" to WebSync.splitTxs(lm(k["txs"])).map { p -> p.map { it["id"] } }) } catch (e: WebSync.TxTooLarge) { mapOf("err" to "tx-too-large") } catch (e: WebSync.MonthTooLarge) { mapOf("err" to "month-too-large") }
        chk("split#$i", same(got, exp)) { "got=${got.toString().take(200)} exp=${exp.toString().take(200)}" }
    }
    lm(c["sendState"]).forEachIndexed { i, k ->
        val pid = k["pid"].toString(); val path = base + WebSync.pfx(pid) + "state"; val st = MemStore()
        k["remote"]?.let { st.docs[path] = m(it) }
        val b = k["base"]?.let { WebSync.Base(WebSync.num(m(it)["rev"]).toLong(), m(m(it)["state"])) }
        val sent = WebSync.stateDocOf(m(k["sent"]))
        val r = WebSync.sendState(st, base, pid, sent, b, "devW", 1L)
        chk("sendState.doc#$i", same(noT(st.docs[path]), noT(m(k["outDoc"])))) { "got=${WebSync.stringify(noT(st.docs[path]))}\nexp=${WebSync.stringify(noT(m(k["outDoc"])))}" }
        val ad = WebSync.adoptState(sent, sent, r.merged, r.conf)
        val expS = m(k["S"]); chk("sendState.local#$i", WebSync.STATE_KEYS.all { key -> same(ad.next[key], expS[key]) }) { "got=${WebSync.stringify(ad.next)}\nexp=${WebSync.stringify(expS)}" }
    }
    lm(c["sendMonth"]).forEachIndexed { i, k ->
        val pid = k["pid"].toString(); val key = k["k"].toString(); val st = MemStore()
        m(k["remote"]).forEach { (p, d) -> st.docs[p] = m(d) }
        val loc = lm(k["local"]); val ltomb = l(k["ltomb"])
        val r = WebSync.sendMonth(st, base, pid, key, loc, ltomb.map { it.toString() }.toSet(), "devW", 1L)
        val exp = m(k["outDocs"])
        chk("sendMonth.docs#$i", st.docs.keys == exp.keys && st.docs.keys.all { p -> same(noT(st.docs[p]), noT(m(exp[p]))) }) { "got=${st.docs.keys} exp=${exp.keys}" }
        val expS = m(k["S"]); val hasO1 = lm(expS["txs"]).any { it["id"] == "o1" }
        val cur = if (hasO1) loc + listOf<J>(mapOf("id" to "o1")) else loc   // o1 مش في الشهر ده: بيفضل زي ما هو
        val ad = WebSync.adoptTxs(cur.map { if (it["id"] == "o1") lm(expS["txs"]).first { x -> x["id"] == "o1" } else it }, ltomb, key, loc, r.merged, r.rt)
        chk("sendMonth.local#$i", same(ad.txs, expS["txs"]) && same(ad.tomb, expS["tomb"])) { "got=${ad.txs.map { it["id"] }}/${ad.tomb} exp=${lm(expS["txs"]).map { it["id"] }}/${expS["tomb"]}" }
    }
    lm(c["sendProfiles"]).forEachIndexed { i, k ->
        val st = MemStore(); k["remote"]?.let { st.docs[base + "profiles"] = m(it) }
        WebSync.sendProfiles(st, base, lm(k["local"]), l(k["gone"]).map { it.toString() }.toSet(), "devW", 1L)
        chk("profiles#$i", same(noT(st.docs[base + "profiles"]), noT(m(k["outDoc"])))) { "got=${WebSync.stringify(noT(st.docs[base + "profiles"]))}\nexp=${WebSync.stringify(noT(m(k["outDoc"])))}" }
    }
    println("SyncDiff: pass=$pass fail=$fail")
    if (fail > 0) System.exit(1)
}
