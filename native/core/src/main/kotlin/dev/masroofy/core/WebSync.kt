package dev.masroofy.core

/**
 * محرك المزامنة المتوافق مع الموقع (index.html 1.6.2) بالحرف: نفس الدمج الثلاثي لمستند state، ودمج الحركات بالـid والـtombstones،
 * وتقسيم الشهور لأجزاء، ودمج الملفات الشخصية. منطق نقي على JSON عام (Map/List) بدون Firebase ولا Android،
 * فيتشغّل في Firestore transaction على الجهاز وفي ذاكرة في الاختبارات.
 * الحقول غير المعروفة بتتحفظ كما هي (عشان الموقع والتطبيق يقدروا يضيفوا حقول من غير ما يبوّظوا بعض).
 * اتقارن بكود الموقع الفعلي في اختبارات تفاضلية (tools/diff). نقطتان مقصودتان: normalize() بتاعة الموقع مش جزء من المزامنة، وjeq هنا مقارنة عميقة غير حساسة لترتيب المفاتيح.
 */
typealias J = Map<String, Any?>

object WebSync {
    const val TOMB_MAX = 8000
    const val MAX_DOC = 800 * 1024
    const val PARTS_MAX = 20
    const val TX_MAX_BYTES = 200 * 1024
    val ARR_KEYS = listOf("accounts", "trusts", "debts", "jams", "goals", "bills", "invs")
    val STATE_KEYS = listOf("accounts", "trusts", "debts", "jams", "goals", "bills", "invs", "cats", "rates", "budgets", "tomb")

    private val MISSING = Any()

    // ---------- أدوات JSON ----------
    fun num(x: Any?): Double = (x as? Number)?.toDouble() ?: 0.0
    private fun g(m: J?, k: String): Any? = if (m != null && m.containsKey(k)) m[k] else MISSING
    @Suppress("UNCHECKED_CAST") private fun asMap(x: Any?): J? = x as? Map<String, Any?>
    @Suppress("UNCHECKED_CAST") private fun asList(x: Any?): List<Any?> = (x as? List<Any?>) ?: emptyList()
    @Suppress("UNCHECKED_CAST") private fun listOfMaps(x: Any?): List<J> = ((x as? List<Any?>) ?: emptyList()).mapNotNull { it as? Map<String, Any?> }

    /** مقارنة عميقة: الأرقام بقيمتها (5 == 5.0)، المفاتيح بدون ترتيب، المصفوفات بالترتيب. */
    fun jeq(a: Any?, b: Any?): Boolean {
        if (a === MISSING || b === MISSING) return a === b
        if (a is Number && b is Number) return a.toDouble() == b.toDouble()
        if (a is Map<*, *> && b is Map<*, *>) return a.size == b.size && a.all { (k, v) -> b.containsKey(k) && jeq(v, b[k]) }
        if (a is List<*> && b is List<*>) return a.size == b.size && a.indices.all { jeq(a[it], b[it]) }
        return a == b
    }

    /** JSON.stringify الخاص بـJS (ترتيب الإدخال، الأرقام الصحيحة بدون .0) — لحساب حجم البايتات بنفس طريقة الموقع. */
    fun stringify(x: Any?): String { val sb = StringBuilder(); write(sb, x); return sb.toString() }
    fun byteLen(x: Any?): Int = (if (x is String) x else stringify(x)).toByteArray(Charsets.UTF_8).size
    private fun write(sb: StringBuilder, x: Any?) {
        when (x) {
            null -> sb.append("null")
            is Boolean -> sb.append(x)
            is Number -> { val d = x.toDouble(); if (d.isNaN() || d.isInfinite()) sb.append("null") else if (d == Math.floor(d) && Math.abs(d) < 1e21) sb.append(d.toLong()) else sb.append(d.toString()) }
            is String -> str(sb, x)
            is Map<*, *> -> { sb.append('{'); var f = true; for ((k, v) in x) { if (v === MISSING) continue; if (!f) sb.append(','); f = false; str(sb, k.toString()); sb.append(':'); write(sb, v) }; sb.append('}') }
            is List<*> -> { sb.append('['); x.forEachIndexed { i, v -> if (i > 0) sb.append(','); write(sb, v) }; sb.append(']') }
            else -> str(sb, x.toString())
        }
    }
    private fun str(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) when {
            c == '"' -> sb.append("\\\""); c == '\\' -> sb.append("\\\\"); c == '\n' -> sb.append("\\n"); c == '\r' -> sb.append("\\r")
            c == '\t' -> sb.append("\\t"); c == '\b' -> sb.append("\\b"); c == '\u000c' -> sb.append("\\f")
            c < ' ' -> sb.append("\\u%04x".format(c.code)); else -> sb.append(c)
        }
        sb.append('"')
    }

    /** Firestore بيرفض الـdouble في حقول `is int` وبيخزّن 100.0 كعدد عشري: نحوّل الأعداد الصحيحة لـLong قبل الكتابة (زي ما JS SDK بيعمل). */
    fun forFirestore(x: Any?): Any? = when (x) {
        is Double -> if (x == Math.floor(x) && Math.abs(x) < 9.0e15) x.toLong() else x
        is Float -> forFirestore(x.toDouble())
        is Map<*, *> -> LinkedHashMap<String, Any?>().also { o -> x.forEach { (k, v) -> o[k.toString()] = forFirestore(v) } }
        is List<*> -> x.map { forFirestore(it) }
        else -> x
    }

    // ---------- دمج الحقول والعناصر ----------
    data class Conflict(val kind: String, val key: String, val id: String, val local: Any?, val remote: Any?, val chosen: String? = null) {
        fun toMap(): J = LinkedHashMap<String, Any?>().also { it["kind"] = kind; it["key"] = key; it["id"] = id; if (local !== MISSING) it["local"] = local; if (remote !== MISSING) it["remote"] = remote; if (chosen != null) it["chosen"] = chosen }
    }

    /** نفس العنصر اتعدّل على الجهازين: حقول مختلفة بتتجمّع، ونفس الحقل بقيمتين = null (تعارض فعلي). */
    fun mergeFields(b: J?, l: J, r: J): J? {
        if (b == null) return null
        val out = LinkedHashMap<String, Any?>()
        for (k in (l.keys + r.keys)) {
            val lv = g(l, k); val rv = g(r, k); val bv = g(b, k)
            val v = when { jeq(lv, rv) -> lv; jeq(lv, bv) -> rv; jeq(rv, bv) -> lv; else -> return null }
            if (v !== MISSING) out[k] = v
        }
        return out
    }

    /** دمج حركات الشهر: بالمعرّف، المحذوف ما يرجعش، والتعديل المتعارض بيتحل بتاريخ التعديل u وبيتسجل. */
    fun mergeTxs(local: List<J>, remote: List<J>, tomb: Set<String>, conf: MutableList<Conflict>): List<J> {
        val rm = LinkedHashMap<Any?, J>(); remote.forEach { t -> if (t["id"] !in tomb) rm[t["id"]] = t }
        val out = ArrayList<J>(); val seen = HashSet<Any?>()
        for (l in local) {
            if (l["id"] in tomb) continue
            seen += l["id"]; val r = rm[l["id"]]
            if (r == null || jeq(l, r)) { out += l; continue }
            val lu = num(l["u"]); val ru = num(r["u"])
            if (lu == ru) { out += l; continue }
            if ((asList(l["h"]).map { num(it) } + lu).toSet().contains(ru)) { out += l; continue }
            if ((asList(r["h"]).map { num(it) } + ru).toSet().contains(lu)) { out += r; continue }
            if (lu == 0.0 || ru == 0.0) { out += if (lu != 0.0) l else r; continue }
            val winL = lu >= ru; out += if (winL) l else r
            conf += Conflict("tx", "txs", l["id"].toString(), l, r, if (winL) "local" else "remote")
        }
        rm.forEach { (id, r) -> if (id !in seen) out += r }
        return out
    }

    data class Merged(val m: J, val conf: List<Conflict>)

    /** دمج ثلاثي لمستند state: B = آخر نسخة متزامنة، L = محلي، R = السحابة. */
    fun merge3(B: J?, L: J, R: J): Merged {
        val m = LinkedHashMap<String, Any?>(); val conf = ArrayList<Conflict>()
        for (k in ARR_KEYS) {
            val b = HashMap<Any?, J>(); listOfMaps(B?.get(k)).forEach { b[it["id"]] = it }
            val l = HashMap<Any?, J>(); listOfMaps(L[k]).forEach { l[it["id"]] = it }
            val r = HashMap<Any?, J>(); listOfMaps(R[k]).forEach { r[it["id"]] = it }
            val order = ArrayList<Any?>(); listOfMaps(L[k]).forEach { order += it["id"] }; listOfMaps(R[k]).forEach { if (!l.containsKey(it["id"])) order += it["id"] }
            val out = ArrayList<J>()
            for (id in order) {
                val bi = b[id]; val li = l[id]; val ri = r[id]; var pick: J? = null
                if (li != null && ri != null) {
                    if (jeq(li, ri)) pick = li
                    else if (bi != null && jeq(li, bi)) pick = ri
                    else if (bi != null && jeq(ri, bi)) pick = li
                    else { val f = mergeFields(bi, li, ri); if (f != null) pick = f else { pick = li; conf += Conflict("item", k, id.toString(), li, ri) } }
                } else if (li != null) {
                    if (bi == null) pick = li else if (jeq(li, bi)) pick = null else { pick = li; conf += Conflict("item", k, id.toString(), li, null) }
                } else if (ri != null) {
                    if (bi == null) pick = ri else if (jeq(ri, bi)) pick = null else { pick = ri; conf += Conflict("item", k, id.toString(), null, ri) }
                }
                if (pick != null) out += pick
            }
            m[k] = out
        }
        fun names(x: Any?, k: String) = asList(asMap(x)?.get(k))
        m["cats"] = linkedMapOf(
            "out" to (names(L["cats"], "out") + names(R["cats"], "out")).distinct(),
            "in" to (names(L["cats"], "in") + names(R["cats"], "in")).distinct())
        val lr = asMap(L["rates"]) ?: emptyMap(); val rr = asMap(R["rates"]) ?: emptyMap()
        m["rates"] = if (num(rr["ts"]) > num(lr["ts"])) rr else lr
        val bb = asMap(B?.get("budgets")) ?: emptyMap(); val lb = asMap(L["budgets"]) ?: emptyMap(); val rb = asMap(R["budgets"]) ?: emptyMap()
        val bud = LinkedHashMap<String, Any?>()
        for (c in (lb.keys + rb.keys)) {
            val x = g(lb, c); val y = g(rb, c); val z = g(bb, c)
            val v = when { jeq(x, y) -> x; jeq(z, x) -> y; jeq(z, y) -> x; else -> { conf += Conflict("budget", "budgets", c, x, y); x } }
            if (v !== MISSING && v != null) bud[c] = v
        }
        m["budgets"] = bud
        m["tomb"] = (asList(L["tomb"]) + asList(R["tomb"])).distinct().takeLast(TOMB_MAX)
        return Merged(m, conf)
    }

    // ---------- تقسيم الشهور ----------
    class TxTooLarge(val txId: Any?) : Exception("حركة حجمها كبير جدًا (الملاحظة طويلة). قصّر الملاحظة.")
    class MonthTooLarge : Exception("الشهر ده كبير أوي (أكتر من $PARTS_MAX جزء)")
    fun partId(k: String, i: Int) = if (i <= 1) k else "$k-p$i"
    fun splitTxs(txs: List<J>): List<List<J>> {
        val parts = ArrayList<List<J>>(); var cur = ArrayList<J>(); var size = 200
        for (t in txs) {
            val b = byteLen(t) + 2; if (b > TX_MAX_BYTES) throw TxTooLarge(t["id"])
            if (cur.isNotEmpty() && (size + b > MAX_DOC || cur.size >= 5000)) { parts += cur; cur = ArrayList(); size = 200 }
            cur += t; size += b
        }
        if (cur.isNotEmpty()) parts += cur
        if (parts.size > PARTS_MAX) throw MonthTooLarge()
        return parts
    }

    // ---------- العمليات على السحابة (داخل transaction) ----------
    interface TxOps { fun get(path: String): J?; fun set(path: String, data: J); fun delete(path: String) }
    fun pfx(pid: String) = if (pid == "main") "" else "p_$pid-"
    fun monthKey(ts: String) = "m-" + ts.take(7)

    data class Base(val rev: Long, val state: J)
    data class StateResult(val merged: J, val conf: List<Conflict>, val rev: Long)

    /** sendState: اقرأ مستند state، لو حد تاني كتب (rev مختلف عن الـbase) ادمج ثلاثي، واكتب rev+1. `sent` = بيانات الجهاز (مفاتيح STATE_KEYS). */
    fun sendState(tx: TxOps, base: String, pid: String, sent: J, B: Base?, devId: String, now: Long): StateResult {
        val path = base + pfx(pid) + "state"; val rem = tx.get(path); val rrev = rem?.get("_rev")?.let { num(it).toLong() } ?: 0L
        var merged: J = sent; var conf: List<Conflict> = emptyList()
        if (rem != null && (B == null || B.rev != rrev)) { val m = merge3(B?.state, sent, stateDocOf(rem)); merged = m.m; conf = m.conf }
        val out = LinkedHashMap<String, Any?>(merged); out["_rev"] = rrev + 1; out["_by"] = devId; out["_t"] = now
        if (byteLen(out) > MAX_DOC) throw IllegalStateException("بيانات الحسابات والمستحقات كبيرة أكتر من الحد الآمن")
        tx.set(path, forFirestore(out) as J)
        return StateResult(merged, conf, rrev + 1)
    }

    /** يطلّع من أي مستند/بيانات مفاتيح state بس، مكمّلة بالافتراضي (freshS) لو ناقصة. */
    fun stateDocOf(x: J): J { val f = freshState(); val o = LinkedHashMap<String, Any?>(); STATE_KEYS.forEach { k -> o[k] = if (x[k] != null) x[k] else f[k] }; return o }
    fun freshState(): J = linkedMapOf("accounts" to emptyList<Any?>(), "trusts" to emptyList<Any?>(), "debts" to emptyList<Any?>(), "jams" to emptyList<Any?>(),
        "goals" to emptyList<Any?>(), "bills" to emptyList<Any?>(), "invs" to emptyList<Any?>(),
        "cats" to linkedMapOf("out" to DEF_OUT, "in" to DEF_IN), "rates" to linkedMapOf("ts" to 0L, "src" to ""), "budgets" to emptyMap<String, Any?>(), "tomb" to emptyList<Any?>())
    val DEF_OUT = listOf("أكل وشرب", "مواصلات", "لعب وترفيه", "فواتير", "ملابس", "صحة", "تعليم", "صدقة", "أقساط", "أخرى")
    val DEF_IN = listOf("شغل / مرتب", "حافز / مكافأة", "منحة", "هدية", "بيع حاجة", "أخرى")

    data class MonthResult(val merged: List<J>, val conf: List<Conflict>, val rt: List<Any?>, val parts: Int)

    /** sendMonth: ادمج حركات الشهر المحلية مع كل أجزاء السحابة (m-YYYY-MM, -p2, ...) بالـid والـtomb، واكتب الأجزاء، واحذف الزائد. */
    fun sendMonth(tx: TxOps, base: String, pid: String, k: String, sent: List<J>, ltomb: Set<String>, devId: String, now: Long): MonthResult {
        val bk = base + pfx(pid) + k
        val rt = asList(tx.get(base + pfx(pid) + "state")?.get("tomb"))
        val existing = ArrayList<Int>(); var remote: List<J> = emptyList()
        for (i in 1..PARTS_MAX + 1) { val d = tx.get(partId(bk, i)); if (d == null) { if (i > 1) break else continue }; existing += i; remote = remote + listOfMaps(d["txs"]) }
        val tomb = ltomb + rt.map { it.toString() }; val conf = ArrayList<Conflict>()
        val merged = mergeTxs(sent, remote, tomb, conf)
        val parts = splitTxs(merged); val rev = if (existing.isNotEmpty()) 1 else 0
        parts.forEachIndexed { idx, txs -> tx.set(partId(bk, idx + 1), forFirestore(linkedMapOf("txs" to txs, "_rev" to (rev + 1), "_by" to devId, "_t" to now)) as J) }
        existing.forEach { i -> if (i > parts.size) tx.delete(partId(bk, i)) }
        return MonthResult(merged, conf, rt, parts.size)
    }

    data class ProfilesResult(val list: List<J>, val gone: List<String>)

    /** sendProfiles: اتحاد القوائم، والمحذوف (gone) ما يرجعش، و"main" دايمًا موجود. */
    fun sendProfiles(tx: TxOps, base: String, local: List<J>, lgone: Set<String>, devId: String, now: Long): ProfilesResult {
        val path = base + "profiles"; val rem = tx.get(path)
        val gone = LinkedHashSet<String>(lgone); asList(rem?.get("gone")).forEach { gone += it.toString() }
        val ids = local.map { it["id"] }.toSet()
        val list = ArrayList<J>(local.filter { it["id"].toString() !in gone || it["id"] == "main" })
        listOfMaps(rem?.get("list")).forEach { if (it["id"] !in ids && it["id"].toString() !in gone) list += it }
        if (list.none { it["id"] == "main" }) list.add(0, linkedMapOf("id" to "main", "name" to "حسابي", "pin" to null, "plen" to 0))
        tx.set(path, forFirestore(linkedMapOf("list" to list, "gone" to gone.toList().takeLast(200), "_by" to devId, "_t" to now)) as J)
        return ProfilesResult(list, gone.toList())
    }

    // ---------- تبنّي النتيجة محليًا بعد الإرسال (لو الجهاز اتعدّل أثناء الحفظ بنحتفظ بالتعديل) ----------
    data class AdoptState(val next: J, val conf: List<Conflict>, val changed: Boolean)
    fun adoptState(cur: J, sent: J, merged: J, conf: List<Conflict>): AdoptState {
        val c = stateDocOf(cur)
        val (next, cf) = if (jeq(c, sent)) merged to conf else { val m = merge3(sent, c, merged); m.m to (conf + m.conf) }
        return AdoptState(next, cf, !jeq(c, next))
    }

    data class AdoptTxs(val txs: List<J>, val tomb: List<Any?>, val changed: Boolean)
    fun adoptTxs(curTxs: List<J>, curTomb: List<Any?>, k: String, sent: List<J>, merged: List<J>, rtomb: List<Any?>): AdoptTxs {
        var ch = false
        val mm = HashMap<Any?, J>(); merged.forEach { mm[it["id"]] = it }; val sm = HashMap<Any?, J>(); sent.forEach { sm[it["id"]] = it }
        val tb = (curTomb + rtomb).toSet(); val next = ArrayList<J>()
        for (c in curTxs) {
            if (monthKey(c["ts"]?.toString() ?: "") != k) { next += c; continue }
            val m = mm[c["id"]]; val s0 = sm[c["id"]]
            if (m != null) { if (s0 != null && jeq(c, s0) && !jeq(c, m)) { next += m; ch = true } else next += c }
            else if (s0 != null && jeq(c, s0)) ch = true
            else next += c
        }
        val have = next.map { it["id"] }.toSet()
        merged.forEach { m -> if (m["id"] !in have && m["id"] !in tb) { next += m; ch = true } }
        val nt = (curTomb + rtomb).distinct().takeLast(TOMB_MAX); if (nt.size != curTomb.size) ch = true
        return AdoptTxs(next, if (nt.size != curTomb.size) nt else curTomb, ch)
    }
}

/** تخزين Firestore في الذاكرة بنفس عقد TxOps (للاختبارات ولمحاكاة جهازين). */
class MemStore(val docs: MutableMap<String, J> = LinkedHashMap()) : WebSync.TxOps {
    override fun get(path: String): J? = docs[path]
    override fun set(path: String, data: J) { docs[path] = WebSync.forFirestore(data) as J }
    override fun delete(path: String) { docs.remove(path) }
}
