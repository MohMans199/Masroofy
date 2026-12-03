package dev.masroofy.app.data

import androidx.room.withTransaction
import dev.masroofy.core.*
import kotlinx.coroutines.runBlocking

/**
 * LocalStore فوق Room (قاعدة لكل ملف شخصي). كل دوال الواجهة متزامنة ومتنادى عليها من عامل المزامنة (خيط خلفي) بس، مش من الـUI.
 * `dbFor(pid)` بتفتح قاعدة الملف الشخصي؛ عملية الملفات الشخصية (profiles) بتتخزّن في قاعدة "main".
 */
class RoomLocal(
    private val dbFor: (String) -> MasroofyDb, private val device: String,
    private val loadProfiles: () -> Pair<List<J>, Set<String>>, private val saveProfiles: (List<J>, Set<String>) -> Unit,
    private val loadPull: () -> Long, private val savePull: (Long) -> Unit
) : LocalStore {
    private fun <T> io(f: suspend () -> T): T = runBlocking { f() }
    private fun now() = System.currentTimeMillis()

    override fun profiles() = loadProfiles()
    override fun applyProfiles(list: List<J>, gone: Set<String>) { saveProfiles(list, gone); list.forEach { dbFor(it["id"].toString()) } }
    override var lastPull: Long get() = loadPull(); set(v) = savePull(v)

    override fun state(pid: String): J = io {
        val db = dbFor(pid); val st = LinkedHashMap<String, Any?>()
        st["accounts"] = db.accounts().all().filter { !it.deleted }.sortedBy { it.ord }.map { it.toJ() }
        st["trusts"] = db.trusts().all().filter { !it.deleted }.map { it.toJ() }
        st["debts"] = db.debts().all().filter { !it.deleted }.map { it.toJ() }
        st["jams"] = db.jams().all().filter { !it.deleted }.map { it.toJ() }
        st["goals"] = db.goals().all().filter { !it.deleted }.map { it.toJ() }
        st["bills"] = db.bills().all().filter { !it.deleted }.map { it.toJ() }
        st["invs"] = db.invs().all().filter { !it.deleted }.map { it.toJ() }
        val cats = db.categories().all()
        st["cats"] = linkedMapOf("out" to cats.filter { it.kind == "out" }.map { it.name }, "in" to cats.filter { it.kind == "in" }.map { it.name })
        val rates = LinkedHashMap<String, Any?>(); val rr = db.rates().all()
        rates["ts"] = rr.firstOrNull { it.key == "ts" }?.value?.toLong() ?: 0L; rates["src"] = db.settings().get("rates_src") ?: ""
        rr.filter { it.key != "ts" }.forEach { rates[it.key] = it.value }
        st["rates"] = rates
        st["budgets"] = LinkedHashMap<String, Any?>().also { m -> db.budgets().all().forEach { m[it.cat] = it.amt } }
        st["tomb"] = (db.tombs().ids() + db.txs().deletedIds()).distinct()
        WebSync.stateDocOf(st)
    }

    @Suppress("UNCHECKED_CAST")
    override fun applyState(pid: String, next: J) = io {
        val db = dbFor(pid); val t = now()
        db.withTransaction {
            fun items(k: String) = (next[k] as? List<Any?>)?.mapNotNull { it as? Map<String, Any?> } ?: emptyList()
            val a = items("accounts"); val aIds = a.map { it["id"].toString() }.toSet()
            a.forEachIndexed { i, j -> db.accounts().upsert(accountFromJ(j, i, t)) }
            db.accounts().all().filter { it.id !in aIds && !it.deleted }.forEach { db.accounts().upsert(it.copy(deleted = true, updatedAt = t)) }
            val tr = items("trusts"); val trIds = tr.map { it["id"].toString() }.toSet()
            tr.forEach { db.trusts().upsert(trustFromJ(it, t)) }; db.trusts().all().filter { it.id !in trIds && !it.deleted }.forEach { db.trusts().upsert(it.copy(deleted = true, updatedAt = t)) }
            val d = items("debts"); val dIds = d.map { it["id"].toString() }.toSet()
            d.forEach { db.debts().upsert(debtFromJ(it, t)) }; db.debts().all().filter { it.id !in dIds && !it.deleted }.forEach { db.debts().upsert(it.copy(deleted = true, updatedAt = t)) }
            val jm = items("jams"); val jIds = jm.map { it["id"].toString() }.toSet()
            jm.forEach { db.jams().upsert(jamFromJ(it, t)) }; db.jams().all().filter { it.id !in jIds && !it.deleted }.forEach { db.jams().upsert(it.copy(deleted = true, updatedAt = t)) }
            val g = items("goals"); val gIds = g.map { it["id"].toString() }.toSet()
            g.forEach { db.goals().upsert(goalFromJ(it, t)) }; db.goals().all().filter { it.id !in gIds && !it.deleted }.forEach { db.goals().upsert(it.copy(deleted = true, updatedAt = t)) }
            val b = items("bills"); val bIds = b.map { it["id"].toString() }.toSet()
            b.forEach { db.bills().upsert(billFromJ(it, t)) }; db.bills().all().filter { it.id !in bIds && !it.deleted }.forEach { db.bills().upsert(it.copy(deleted = true, updatedAt = t)) }
            val iv = items("invs"); val ivIds = iv.map { it["id"].toString() }.toSet()
            iv.forEach { db.invs().upsert(invFromJ(it, t)) }; db.invs().all().filter { it.id !in ivIds && !it.deleted }.forEach { db.invs().upsert(it.copy(deleted = true, updatedAt = t)) }
            (next["cats"] as? Map<String, Any?>)?.let { c ->
                db.categories().clear()
                (c["out"] as? List<*>)?.forEachIndexed { i, n -> db.categories().upsert(CategoryEntity("out", n.toString(), i)) }
                (c["in"] as? List<*>)?.forEachIndexed { i, n -> db.categories().upsert(CategoryEntity("in", n.toString(), i)) }
            }
            (next["rates"] as? Map<String, Any?>)?.let { r ->
                db.rates().clear(); r.forEach { (k, v) -> if (k == "src") db.settings().put(SettingEntity("rates_src", v.toString())) else if (v is Number) db.rates().upsert(RateEntity(k, v.toDouble())) }
            }
            (next["budgets"] as? Map<String, Any?>)?.let { bm -> db.budgets().clear(); bm.forEach { (k, v) -> if (v is Number) db.budgets().upsert(BudgetEntity(k, v.toDouble())) } }
            val tomb = (next["tomb"] as? List<*>)?.map { it.toString() } ?: emptyList()
            tomb.forEach { db.tombs().add(TombEntity(it, t)) }
            val live = db.txs().deletedIds().toSet()
            tomb.filter { it !in live }.forEach { id -> db.txs().get(id)?.let { x -> if (!x.deleted) db.txs().upsert(x.copy(deleted = true, updatedAt = maxOf(x.updatedAt, t))) } }
        }
    }

    override fun monthKeys(pid: String): Set<String> = io { dbFor(pid).txs().monthKeys().map { "m-$it" }.toSet() }
    override fun monthTxs(pid: String, k: String): List<J> = io { dbFor(pid).txs().month(k.removePrefix("m-")).filter { !it.deleted }.map { it.toJ() } }

    override fun applyMonth(pid: String, k: String, txs: List<J>, tomb: List<Any?>) = io {
        val db = dbFor(pid); val t = now()
        db.withTransaction {
            val ids = txs.map { it["id"].toString() }.toSet()
            txs.forEach { db.txs().upsert(txFromJ(it, device)) }
            tomb.forEach { db.tombs().add(TombEntity(it.toString(), t)) }
            val tombSet = tomb.map { it.toString() }.toSet()
            db.txs().month(k.removePrefix("m-")).filter { !it.deleted && it.id !in ids }.forEach { db.txs().upsert(it.copy(deleted = true, updatedAt = maxOf(it.updatedAt, t))) }
            tombSet.forEach { id -> db.txs().get(id)?.let { x -> if (!x.deleted) db.txs().upsert(x.copy(deleted = true)) } }
        }
    }

    override fun base(pid: String): WebSync.Base? = io { dbFor(pid).syncBase().get()?.let { b -> @Suppress("UNCHECKED_CAST") (MiniJson.parse(b.state) as? Map<String, Any?>)?.let { WebSync.Base(b.rev, it) } } }
    override fun setBase(pid: String, b: WebSync.Base) = io { dbFor(pid).syncBase().put(SyncBaseEntity(1, b.rev, b.state.json())) }

    // طابور العمليات: كل قاعدة ملف شخصي ليها طابورها. عملية "profiles" بتتخزن في قاعدة main.
    override fun pending(): List<PendingOp> = io {
        val (list, _) = loadProfiles(); val out = ArrayList<PendingOp>()
        for (pid in list.map { it["id"].toString() }.ifEmpty { listOf("main") }) dbFor(pid).sync().pending().forEach { out += PendingOp(if (it.docKey == "profiles") "" else pid, it.docKey, it.seq) }
        out
    }
    override fun enqueue(pid: String, doc: String) = io { dbFor(if (pid.isEmpty()) "main" else pid).sync().enqueue(SyncOpEntity(docKey = doc, op = "sync", payload = "", createdAt = now())) }
    override fun complete(op: PendingOp) = io { dbFor(if (op.pid.isEmpty()) "main" else op.pid).sync().complete(op.doc, op.stamp) }

    override fun addConflicts(pid: String, conf: List<WebSync.Conflict>) = io {
        val db = dbFor(pid); val t = now()
        conf.forEach { c -> val m = c.toMap()
            db.conflicts().upsert(ConflictEntity("${c.kind}|${c.key}|${c.id}", c.kind, c.key, c.id, WebSync.stringify(m["local"]), WebSync.stringify(m["remote"]), c.chosen ?: "", t)) }
    }
}
