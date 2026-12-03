package dev.masroofy.core

/** محاكاة أجهزة (موقع/أندرويد) على Firestore وهمي واحد: السيناريوهات + اختبار عشوائي للتقارب (convergence). */
private var pass = 0
private var fail = 0
private fun chk(name: String, ok: Boolean, d: () -> String = { "" }) { if (ok) { pass++; println("PASS $name") } else { fail++; println("FAIL $name ${d().take(500)}") } }
private fun jeq(a: Any?, b: Any?) = WebSync.jeq(a, b)

@Suppress("UNCHECKED_CAST")
class MemLocal(val dev: String) : LocalStore {
    class P { var state: MutableMap<String, Any?> = LinkedHashMap(WebSync.freshState().filterKeys { it != "tomb" }); val txs = ArrayList<J>(); val tomb = ArrayList<String>(); var base: WebSync.Base? = null }
    val ps = LinkedHashMap<String, P>().also { it["main"] = P() }
    var plist: List<J> = listOf(linkedMapOf("id" to "main", "name" to "حسابي", "pin" to null, "plen" to 0)); var gone: Set<String> = emptySet()
    val pend = LinkedHashMap<String, PendingOp>(); var stampN = 0L; override var lastPull = 0L
    val conflicts = ArrayList<WebSync.Conflict>()
    private fun p(pid: String) = ps.getOrPut(pid) { P() }
    override fun profiles() = plist to gone
    override fun applyProfiles(list: List<J>, gone: Set<String>) { plist = list; this.gone = gone; list.forEach { p(it["id"].toString()) } }
    override fun state(pid: String): J { val x = p(pid); return WebSync.stateDocOf(LinkedHashMap(x.state).also { it["tomb"] = x.tomb.toList() }) }
    override fun applyState(pid: String, next: J) { val x = p(pid); WebSync.STATE_KEYS.filter { it != "tomb" }.forEach { x.state[it] = next[it] }
        x.tomb.clear(); (next["tomb"] as List<*>).forEach { x.tomb += it.toString() }; x.txs.removeAll { it["id"].toString() in x.tomb } }
    override fun monthKeys(pid: String) = p(pid).txs.map { WebSync.monthKey(it["ts"].toString()) }.toSet()
    override fun monthTxs(pid: String, k: String) = p(pid).txs.filter { WebSync.monthKey(it["ts"].toString()) == k }
    override fun applyMonth(pid: String, k: String, txs: List<J>, tomb: List<Any?>) { val x = p(pid)
        x.txs.removeAll { WebSync.monthKey(it["ts"].toString()) == k }; x.txs.addAll(txs); tomb.forEach { if (it.toString() !in x.tomb) x.tomb += it.toString() }; x.txs.removeAll { it["id"].toString() in x.tomb } }
    override fun base(pid: String) = p(pid).base
    override fun setBase(pid: String, b: WebSync.Base) { p(pid).base = b }
    override fun pending() = pend.values.toList()
    override fun enqueue(pid: String, doc: String) { pend[pid + "|" + doc] = PendingOp(pid, doc, ++stampN) }
    override fun complete(op: PendingOp) { if (pend[op.pid + "|" + op.doc]?.stamp == op.stamp) pend.remove(op.pid + "|" + op.doc) }
    override fun addConflicts(pid: String, conf: List<WebSync.Conflict>) { conflicts += conf }

    // عمليات المستخدم (زي الموقع: touchTx + markDirty)
    fun addTx(pid: String, t: J, now: Long) { val u = maxOf(now, 0L); p(pid).txs += LinkedHashMap(t).also { it["u"] = u }; enqueue(pid, WebSync.monthKey(t["ts"].toString())) }
    fun editTx(pid: String, id: String, f: (MutableMap<String, Any?>) -> Unit, now: Long) { val x = p(pid); val i = x.txs.indexOfFirst { it["id"] == id }; if (i < 0) return
        val prev = x.txs[i]; val n = LinkedHashMap(prev); f(n); val pu = WebSync.num(prev["u"]).toLong(); n["h"] = ((prev["h"] as? List<*>)?.map { WebSync.num(it) } ?: emptyList()).plus(pu.toDouble()).takeLast(8); n["u"] = maxOf(now, pu + 1); x.txs[i] = n; enqueue(pid, WebSync.monthKey(n["ts"].toString())) }
    fun delTx(pid: String, id: String) { val x = p(pid); val t = x.txs.firstOrNull { it["id"] == id } ?: return; x.txs.remove(t); x.tomb += id; enqueue(pid, WebSync.monthKey(t["ts"].toString())); enqueue(pid, "state") }
    @Suppress("UNCHECKED_CAST") fun editItem(pid: String, key: String, id: String, f: (MutableMap<String, Any?>) -> Unit) { val x = p(pid); val l = (x.state[key] as List<J>).toMutableList(); val i = l.indexOfFirst { it["id"] == id }; if (i < 0) return
        l[i] = LinkedHashMap(l[i]).also(f); x.state[key] = l; enqueue(pid, "state") }
    @Suppress("UNCHECKED_CAST") fun addItem(pid: String, key: String, it: J) { val x = p(pid); x.state[key] = (x.state[key] as List<J>) + it; enqueue(pid, "state") }
    @Suppress("UNCHECKED_CAST") fun delItem(pid: String, key: String, id: String) { val x = p(pid); x.state[key] = (x.state[key] as List<J>).filter { it["id"] != id }; enqueue(pid, "state") }
    fun setBudget(pid: String, c: String, v: Double?) { val x = p(pid); @Suppress("UNCHECKED_CAST") val b = LinkedHashMap(x.state["budgets"] as Map<String, Any?>); if (v == null) b.remove(c) else b[c] = v; x.state["budgets"] = b; enqueue(pid, "state") }
    fun allTxIds(pid: String) = p(pid).txs.map { it["id"].toString() }.sorted()
    fun snapshot(pid: String): J = linkedMapOf("state" to state(pid).filterKeys { it != "tomb" }.mapValues { (k, v) -> if (k in WebSync.ARR_KEYS) (v as List<J>).sortedBy { it["id"].toString() } else v }, "txs" to p(pid).txs.sortedBy { it["id"].toString() }, "tomb" to p(pid).tomb.sorted())
}

private fun tx(id: String, ts: String, amt: Double = 10.0, acc: String = "a1") = linkedMapOf<String, Any?>("id" to id, "t" to "out", "ts" to ts, "acc" to acc, "amt" to amt, "note" to "", "sg" to -1, "egp" to amt)
private fun acct(id: String, name: String) = linkedMapOf<String, Any?>("id" to id, "name" to name, "type" to "cash", "unit" to "EGP", "open" to 0)

private class World { var t = 1000L; val clock = { ++t }; val remote = MemRemote()
    fun sync(d: MemLocal, devId: String = d.dev): SyncCycle.Report = SyncCycle(d, remote, devId, "", clock).run()
    fun settle(vararg ds: MemLocal) { repeat(3) { ds.forEach { sync(it) } } } }

fun main() {
    // 1) جهاز ينشئ بيانات أوفلاين، التاني فاضي: بعد المزامنة يتطابقوا
    run { val w = World(); val a = MemLocal("A"); val b = MemLocal("B")
        a.addItem("main", "accounts", acct("a1", "كاش")); a.addTx("main", tx("t1", "2026-05-03T10:00:00"), w.clock()); a.addTx("main", tx("t2", "2026-06-03T10:00:00"), w.clock())
        a.addItem("main", "jams", linkedMapOf("id" to "j1", "name" to "جمعية", "monthly" to 500, "months" to 10))
        w.settle(a, b)
        chk("L1 فاضي يستلم كل حاجة", jeq(a.snapshot("main"), b.snapshot("main")) && b.allTxIds("main") == listOf("t1", "t2")) { "${a.snapshot("main")} vs ${b.snapshot("main")}" } }
    // 2) تعديل حقول مختلفة لنفس الحساب على جهازين: بيتجمّعوا بدون تعارض
    run { val w = World(); val a = MemLocal("A"); val b = MemLocal("B")
        a.addItem("main", "accounts", acct("a1", "كاش")); w.settle(a, b)
        a.editItem("main", "accounts", "a1") { it["name"] = "كاش جديد" }; b.editItem("main", "accounts", "a1") { it["open"] = 500 }
        w.settle(a, b); val acc = (a.state("main")["accounts"] as List<J>)[0]
        chk("L2 حقول مختلفة اتدمجت", acc["name"] == "كاش جديد" && WebSync.num(acc["open"]) == 500.0 && jeq(a.snapshot("main"), b.snapshot("main")) && a.conflicts.isEmpty() && b.conflicts.isEmpty()) { "$acc" } }
    // 3) نفس الحقل بقيمتين: تعارض متسجّل، والجهازين يتقاربوا
    run { val w = World(); val a = MemLocal("A"); val b = MemLocal("B")
        a.addItem("main", "accounts", acct("a1", "كاش")); w.settle(a, b)
        a.editItem("main", "accounts", "a1") { it["name"] = "X" }; b.editItem("main", "accounts", "a1") { it["name"] = "Y" }
        w.settle(a, b)
        chk("L3 تعارض فعلي: تقارب + تسجيل", jeq(a.snapshot("main"), b.snapshot("main")) && (a.conflicts + b.conflicts).isNotEmpty()) { "${a.snapshot("main")}\n${b.snapshot("main")}" } }
    // 4) حذف حركة على جهاز مع تعديلها (أقدم) على الآخر: الحذف يكسب وما يرجعش
    run { val w = World(); val a = MemLocal("A"); val b = MemLocal("B")
        a.addTx("main", tx("t1", "2026-05-03T10:00:00"), w.clock()); w.settle(a, b)
        a.delTx("main", "t1"); b.editTx("main", "t1", { it["note"] = "edit" }, w.clock()); w.settle(a, b)
        chk("L4 الحذف مزامَن ومفيش إحياء", a.allTxIds("main").isEmpty() && b.allTxIds("main").isEmpty() && "t1" in b.state("main")["tomb"] as List<*>) { "${a.allTxIds("main")} ${b.allTxIds("main")}" } }
    // 5) إضافات على نفس الشهر من جهازين: اتحاد بدون تكرار
    run { val w = World(); val a = MemLocal("A"); val b = MemLocal("B")
        a.addTx("main", tx("a1", "2026-05-03T10:00:00"), w.clock()); b.addTx("main", tx("b1", "2026-05-04T10:00:00"), w.clock()); b.addTx("main", tx("b2", "2026-05-05T10:00:00"), w.clock())
        w.settle(a, b); chk("L5 اتحاد الحركات", a.allTxIds("main") == listOf("a1", "b1", "b2") && jeq(a.snapshot("main"), b.snapshot("main"))) { "${a.allTxIds("main")}" } }
    // 6) انقطاع النت: العمليات تفضل معلّقة، وبعد الرجوع تتزامن، وإعادة التشغيل مش بتغيّر حاجة (idempotent)
    run { val w = World(); val a = MemLocal("A"); val b = MemLocal("B")
        a.addTx("main", tx("t1", "2026-05-03T10:00:00"), w.clock()); w.remote.offline = true
        val failed = runCatching { w.sync(a) }.isFailure
        val stillPending = a.pending().isNotEmpty()
        w.remote.offline = false; w.settle(a, b); val before = w.remote.store.docs.toString(); w.settle(a, b)
        chk("L6 أوفلاين: لا فقدان ولا تكرار", failed && stillPending && a.pending().isEmpty() && b.allTxIds("main") == listOf("t1") && before == w.remote.store.docs.toString()) { "failed=$failed pend=$stillPending" } }
    // 7) تعديل أثناء الرفع ما بيضيعش (complete بالـstamp)
    run { val w = World(); val a = MemLocal("A"); a.addTx("main", tx("t1", "2026-05-03T10:00:00"), w.clock()); val op = a.pending().first()
        a.addTx("main", tx("t2", "2026-05-04T10:00:00"), w.clock()); a.complete(op)
        chk("L7 العملية الأحدث تفضل معلّقة", a.pending().size == 1 && a.pending()[0].doc == "m-2026-05" && a.pending()[0].stamp > op.stamp) }
    // 8) ملف شخصي تاني + الحذف
    run { val w = World(); val a = MemLocal("A"); val b = MemLocal("B")
        a.applyProfiles(a.plist + linkedMapOf<String, Any?>("id" to "p7", "name" to "أخويا", "pin" to null, "plen" to 0), emptySet()); a.enqueue("", "profiles")
        a.addItem("p7", "accounts", acct("x1", "حسابه")); a.addTx("p7", tx("z1", "2026-05-03T10:00:00", acc = "x1"), w.clock())
        w.settle(a, b)
        chk("L8 ملف شخصي تاني بيانات منفصلة", b.plist.size == 2 && b.allTxIds("p7") == listOf("z1") && b.allTxIds("main").isEmpty() && w.remote.store.docs.keys.containsAll(listOf("p_p7-state", "p_p7-m-2026-05", "profiles"))) { "${b.plist} ${w.remote.store.docs.keys}" }
        a.applyProfiles(a.plist.filter { it["id"] != "p7" }, setOf("p7")); a.enqueue("", "profiles"); w.settle(a, b)
        chk("L9 حذف الملف الشخصي بيتزامن", b.plist.none { it["id"] == "p7" } && "p7" in b.gone) }
    // 9) شهر كبير: بيتقسّم لأجزاء والجهاز التاني بيجمعها كلها
    run { val w = World(); val a = MemLocal("A"); val b = MemLocal("B")
        repeat(30) { i -> a.addTx("main", tx("big$i", "2026-05-10T10:00:00").also { it["note"] = "ي".repeat(40000) }, w.clock()) }
        w.settle(a, b); chk("L10 شهر متعدد الأجزاء يتجمّع", b.allTxIds("main").size == 30 && w.remote.store.docs.keys.any { it.startsWith("m-2026-05-p2") }) { "${b.allTxIds("main").size} ${w.remote.store.docs.keys}" } }
    // 10) تقارب عشوائي بين 3 أجهزة
    run { var bad = 0; var seedV = 99L; val rnd = { seedV = (seedV * 6364136223846793005L + 1442695040888963407L); ((seedV ushr 33).toInt() and 0x7fffffff) }
        for (round in 0 until 150) { val w = World(); val ds = listOf(MemLocal("A"), MemLocal("B"), MemLocal("C")); val ids = ArrayList<String>(); var n = 0
            ds[0].addItem("main", "accounts", acct("a1", "كاش")); w.settle(*ds.toTypedArray())
            repeat(25) { val d = ds[rnd() % 3]; when (rnd() % 8) {
                0, 1 -> { val id = "t${n++}"; ids += id; d.addTx("main", tx(id, "2026-0${5 + rnd() % 2}-1${rnd() % 9}T10:00:00", (rnd() % 90 + 1).toDouble()), w.clock()) }
                2 -> if (ids.isNotEmpty()) d.editTx("main", ids[rnd() % ids.size], { it["note"] = "n${rnd() % 4}" }, w.clock())
                3 -> if (ids.isNotEmpty()) d.delTx("main", ids[rnd() % ids.size])
                4 -> d.editItem("main", "accounts", "a1") { it["name"] = "N${rnd() % 3}" }
                5 -> d.addItem("main", "goals", linkedMapOf("id" to "g${n++}", "name" to "هدف", "target" to rnd() % 500))
                6 -> d.setBudget("main", "أكل", if (rnd() % 3 == 0) null else (rnd() % 5 * 100).toDouble())
                else -> w.sync(d) } }
            w.settle(*ds.toTypedArray()); w.settle(*ds.toTypedArray())
            val s0 = ds[0].snapshot("main"); if (!(jeq(s0, ds[1].snapshot("main")) && jeq(s0, ds[2].snapshot("main")))) { bad++; if (bad == 1) println("DIVERGED round=$round\n${ds[0].snapshot("main")}\n${ds[1].snapshot("main")}\n${ds[2].snapshot("main")}") } }
        chk("L11 150 جولة عشوائية × 3 أجهزة بتتقارب", bad == 0) { "diverged=$bad" } }
    println("SyncCycle: pass=$pass fail=$fail"); if (fail > 0) System.exit(1)
}
