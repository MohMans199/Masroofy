package dev.masroofy.core

/**
 * دورة المزامنة الكاملة (سحب ثم دمج ثم رفع) كمنطق نقي فوق واجهتين:
 *  - LocalStore: قاعدة الجهاز (Room على Android، ذاكرة في الاختبارات)
 *  - Remote: Firestore (transaction حقيقي على Android، MemRemote في الاختبارات)
 * القاعدة: السحب = دمج (مش استبدال)، فمفيش حاجة محلية بتضيع. الرفع بيتم داخل transaction بنفس منطق الموقع (WebSync).
 * أي استثناء (انقطاع نت مثلًا) بيطلع بره والعمليات بتفضل معلّقة: العامل بيعيد المحاولة ومفيش بيانات بتضيع.
 */
interface LocalStore {
    fun profiles(): Pair<List<J>, Set<String>>                       // قائمة الملفات + المحذوفة (gone)
    fun applyProfiles(list: List<J>, gone: Set<String>)
    fun state(pid: String): J                                        // مفاتيح STATE_KEYS (tomb = كل الحركات المحذوفة)
    fun applyState(pid: String, next: J)
    fun monthKeys(pid: String): Set<String>
    fun monthTxs(pid: String, k: String): List<J>                    // حركات الشهر الحية فقط
    fun applyMonth(pid: String, k: String, txs: List<J>, tomb: List<Any?>) // يستبدل حركات الشهر ويضيف tomb؛ الناقص = محذوف
    fun base(pid: String): WebSync.Base?
    fun setBase(pid: String, b: WebSync.Base)
    fun pending(): List<PendingOp>
    fun enqueue(pid: String, doc: String)                            // doc = "profiles" | "state" | "m-YYYY-MM"
    fun complete(op: PendingOp)                                      // يمسح العملية لو ما اتغيّرتش أثناء الرفع، وإلا تفضل
    fun addConflicts(pid: String, conf: List<WebSync.Conflict>)
    var lastPull: Long
}
data class PendingOp(val pid: String, val doc: String, val stamp: Long = 0)

interface Remote {
    fun <T> transaction(fn: (WebSync.TxOps) -> T): T
    fun docsChangedSince(t: Long): Map<String, J>                    // مستندات users/{uid}/docs اللي _t بتاعها > t
    fun read(path: String): J?
}

class SyncCycle(private val local: LocalStore, private val remote: Remote, private val devId: String, private val base: String = "", private val now: () -> Long = { System.currentTimeMillis() }) {
    data class Report(var pulledDocs: Int = 0, var pushed: Int = 0, var conflicts: Int = 0)
    private val docRe = Regex("^(?:p_([A-Za-z0-9]+)-)?(state|profiles|m-\\d{4}-\\d{2})(?:-p(\\d{1,2}))?$")
    private val OVERLAP = 10 * 60 * 1000L

    private fun parse(id: String): Triple<String, String, Int>? {
        val m = docRe.matchEntire(id) ?: return null
        val kind = m.groupValues[2]; if (kind == "state" || kind == "profiles") { if (m.groupValues[3].isNotEmpty()) return null }
        return Triple(m.groupValues[1].ifEmpty { "main" }, kind, m.groupValues[3].ifEmpty { "1" }.toInt())
    }

    fun run(): Report {
        val rep = Report(); val since = maxOf(0L, local.lastPull - OVERLAP)
        val docs = remote.docsChangedSince(since); var maxT = 0L
        docs.values.forEach { maxT = maxOf(maxT, WebSync.num(it["_t"]).toLong()) }
        val parsed = docs.mapNotNull { (id, d) -> parse(id)?.let { Triple(it, id, d) } }
        rep.pulledDocs = parsed.size
        // 1) الملفات الشخصية
        parsed.firstOrNull { it.first.second == "profiles" }?.let { pullProfiles(it.third) }
        // 2) state لكل ملف، 3) الشهور المتغيّرة
        val pids = parsed.map { it.first.first }.toSortedSet()
        for (pid in pids) {
            parsed.firstOrNull { it.first.first == pid && it.first.second == "state" }?.let { rep.conflicts += pullState(pid, it.third) }
            val months = parsed.filter { it.first.first == pid && it.first.second.startsWith("m-") }.map { it.first.second }.toSortedSet()
            for (k in months) rep.conflicts += pullMonth(pid, k)
        }
        // 4) الرفع
        for (op in local.pending().sortedBy { rank(it.doc) }) { rep.conflicts += push(op); rep.pushed++ }
        local.lastPull = maxOf(local.lastPull, maxT)
        return rep
    }
    private fun rank(d: String) = if (d == "profiles") 0 else if (d == "state") 1 else 2

    // ---------- سحب ----------
    private fun pullProfiles(rem: J) {
        val (ll, lg) = local.profiles()
        val gone = LinkedHashSet<String>(lg); (rem["gone"] as? List<*>)?.forEach { gone += it.toString() }
        val ids = ll.map { it["id"] }.toSet()
        val list = ArrayList<J>(ll.filter { it["id"].toString() !in gone || it["id"] == "main" })
        (rem["list"] as? List<*>)?.forEach { x -> @Suppress("UNCHECKED_CAST") val p = x as? Map<String, Any?> ?: return@forEach; if (p["id"] !in ids && p["id"].toString() !in gone) list += p }
        if (list.none { it["id"] == "main" }) list.add(0, linkedMapOf("id" to "main", "name" to "حسابي", "pin" to null, "plen" to 0))
        if (!WebSync.jeq(list, ll) || gone != lg) local.applyProfiles(list, gone)
        val remList = (rem["list"] as? List<*>) ?: emptyList<Any?>()
        if (!WebSync.jeq(list, remList) || !WebSync.jeq(gone.toList(), (rem["gone"] as? List<*>) ?: emptyList<Any?>())) local.enqueue("", "profiles")
    }

    private fun pullState(pid: String, rem: J): Int {
        val rrev = rem["_rev"]?.let { WebSync.num(it).toLong() } ?: 0L
        val B = local.base(pid)
        if (B != null && B.rev == rrev) return 0
        val R = WebSync.stateDocOf(rem); val L = local.state(pid)
        val m = WebSync.merge3(B?.state, L, R)
        val ad = WebSync.adoptState(local.state(pid), L, m.m, m.conf)
        if (ad.changed) local.applyState(pid, ad.next)
        local.setBase(pid, WebSync.Base(rrev, R))
        if (!WebSync.jeq(WebSync.stateDocOf(ad.next), R)) local.enqueue(pid, "state")
        if (ad.conf.isNotEmpty()) local.addConflicts(pid, ad.conf)
        return ad.conf.size
    }

    private fun readMonth(pid: String, k: String): Pair<List<J>, Boolean> {
        val bk = base + WebSync.pfx(pid) + k; var all: List<J> = emptyList(); var any = false
        for (i in 1..WebSync.PARTS_MAX + 1) { val d = remote.read(WebSync.partId(bk, i)); if (d == null) { if (i > 1) break else continue }; any = true
            @Suppress("UNCHECKED_CAST") all = all + ((d["txs"] as? List<Any?>) ?: emptyList()).mapNotNull { it as? Map<String, Any?> } }
        return all to any
    }

    private fun pullMonth(pid: String, k: String): Int {
        val (remoteTxs, _) = readMonth(pid, k)
        val rtomb = ((remote.read(base + WebSync.pfx(pid) + "state")?.get("tomb") as? List<*>) ?: emptyList<Any?>()).map { it.toString() }
        val localTomb = (local.state(pid)["tomb"] as? List<*>)?.map { it.toString() } ?: emptyList()
        val sent = local.monthTxs(pid, k); val conf = ArrayList<WebSync.Conflict>()
        val merged = WebSync.mergeTxs(sent, remoteTxs, (localTomb + rtomb).toSet(), conf)
        val ad = WebSync.adoptTxs(local.monthTxs(pid, k), localTomb, k, sent, merged, rtomb)
        if (ad.changed) local.applyMonth(pid, k, ad.txs.filter { WebSync.monthKey(it["ts"]?.toString() ?: "") == k }, ad.tomb)
        if (!sameSet(merged, remoteTxs)) local.enqueue(pid, k)
        if (conf.isNotEmpty()) local.addConflicts(pid, conf)
        return conf.size
    }
    private fun sameSet(a: List<J>, b: List<J>): Boolean { val bm = b.associateBy { it["id"] }; return a.size == b.size && a.all { x -> bm[x["id"]]?.let { WebSync.jeq(x, it) } == true } }

    // ---------- رفع ----------
    private fun push(op: PendingOp): Int {
        val conf: List<WebSync.Conflict>
        when {
            op.doc == "profiles" -> {
                val (ll, lg) = local.profiles(); val r = remote.transaction { tx -> WebSync.sendProfiles(tx, base, ll, lg, devId, now()) }
                local.applyProfiles(r.list, r.gone.toSet()); conf = emptyList()
            }
            op.doc == "state" -> {
                val sent = WebSync.stateDocOf(local.state(op.pid)); val B = local.base(op.pid)
                val r = remote.transaction { tx -> WebSync.sendState(tx, base, op.pid, sent, B, devId, now()) }
                local.setBase(op.pid, WebSync.Base(r.rev, r.merged))
                val ad = WebSync.adoptState(local.state(op.pid), sent, r.merged, r.conf); if (ad.changed) local.applyState(op.pid, ad.next)
                conf = ad.conf
            }
            else -> {
                val k = op.doc; val sent = local.monthTxs(op.pid, k); val lt = (local.state(op.pid)["tomb"] as? List<*>)?.map { it.toString() }?.toSet() ?: emptySet()
                val r = remote.transaction { tx -> WebSync.sendMonth(tx, base, op.pid, k, sent, lt, devId, now()) }
                val ad = WebSync.adoptTxs(local.monthTxs(op.pid, k), lt.toList(), k, sent, r.merged, r.rt)
                if (ad.changed) local.applyMonth(op.pid, k, ad.txs.filter { WebSync.monthKey(it["ts"]?.toString() ?: "") == k }, ad.tomb)
                conf = r.conf
            }
        }
        local.complete(op)
        if (conf.isNotEmpty()) local.addConflicts(op.pid, conf)
        return conf.size
    }
}

/** Firestore وهمي في الذاكرة (للاختبارات ومحاكاة أجهزة متعددة). transaction هنا متسلسل. */
class MemRemote(val store: MemStore = MemStore(), var offline: Boolean = false) : Remote {
    override fun <T> transaction(fn: (WebSync.TxOps) -> T): T { check(!offline) { "offline" }; return fn(store) }
    override fun docsChangedSince(t: Long): Map<String, J> {
        check(!offline) { "offline" }
        return store.docs.filter { (_, v) -> WebSync.num(v["_t"]) > t }
    }
    override fun read(path: String): J? { check(!offline) { "offline" }; return store.docs[path] }
}
